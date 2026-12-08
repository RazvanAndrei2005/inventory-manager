import type { ApiErrorResponse, JwtResponse, PageResponse, Product } from "@/types/api";

export const API_BASE_URL =
  process.env.NEXT_PUBLIC_API_URL?.replace(/\/+$/, "") ||
  "https://inventory-manager-cyfw.onrender.com";

const LEGACY_ACCESS_TOKEN_KEY = "im_access_token";
const REFRESH_TOKEN_KEY = "im_refresh_token";
const AUTH_CHANNEL_NAME = "im_auth";

let inMemoryAccessToken: string | null = null;
let authChannel: BroadcastChannel | null = null;
const authExpiredListeners = new Set<() => void>();
const sessionReceivedListeners = new Set<() => void>();

function ensureAuthChannel(): BroadcastChannel | null {
  if (typeof window === "undefined" || typeof BroadcastChannel === "undefined") {
    return null;
  }
  if (!authChannel) {
    authChannel = new BroadcastChannel(AUTH_CHANNEL_NAME);
    authChannel.onmessage = (event: MessageEvent<{ type?: string; accessToken?: string; refreshToken?: string }>) => {
      const msg = event.data;
      if (msg?.type === "tokens" && msg.refreshToken) {
        if (msg.accessToken) {
          inMemoryAccessToken = msg.accessToken;
        }
        sessionStorage.setItem(REFRESH_TOKEN_KEY, msg.refreshToken);
        for (const listener of sessionReceivedListeners) {
          listener();
        }
        sessionReceivedListeners.clear();
      } else if (msg?.type === "request_session") {
        const refreshToken = sessionStorage.getItem(REFRESH_TOKEN_KEY);
        if (refreshToken) {
          authChannel?.postMessage({
            type: "tokens",
            accessToken: inMemoryAccessToken ?? undefined,
            refreshToken,
          });
        }
      } else if (msg?.type === "logout") {
        inMemoryAccessToken = null;
        sessionStorage.removeItem(REFRESH_TOKEN_KEY);
        notifyAuthExpired();
      }
    };
  }
  return authChannel;
}

function purgeLegacyLocalStorage(): void {
  if (typeof window === "undefined") return;
  localStorage.removeItem(LEGACY_ACCESS_TOKEN_KEY);
  localStorage.removeItem(REFRESH_TOKEN_KEY);
}

function notifyAuthExpired(): void {
  for (const listener of authExpiredListeners) {
    listener();
  }
}

export function onAuthExpired(listener: () => void): () => void {
  ensureAuthChannel();
  authExpiredListeners.add(listener);
  return () => {
    authExpiredListeners.delete(listener);
  };
}

export class ApiError extends Error {
  status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

export function getStoredTokens(): { accessToken: string | null; refreshToken: string | null } {
  if (typeof window === "undefined") {
    return { accessToken: null, refreshToken: null };
  }
  purgeLegacyLocalStorage();
  ensureAuthChannel();
  return {
    accessToken: inMemoryAccessToken,
    refreshToken: sessionStorage.getItem(REFRESH_TOKEN_KEY),
  };
}

export function setStoredTokens(accessToken: string, refreshToken: string): void {
  if (typeof window === "undefined") return;
  purgeLegacyLocalStorage();
  inMemoryAccessToken = accessToken;
  sessionStorage.setItem(REFRESH_TOKEN_KEY, refreshToken);
  ensureAuthChannel()?.postMessage({ type: "tokens", accessToken, refreshToken });
}

export function clearStoredTokens(broadcast = true): void {
  if (typeof window === "undefined") return;
  purgeLegacyLocalStorage();
  inMemoryAccessToken = null;
  sessionStorage.removeItem(REFRESH_TOKEN_KEY);
  if (broadcast) {
    ensureAuthChannel()?.postMessage({ type: "logout" });
  }
}

export function requestSessionFromTabs(timeoutMs = 100): Promise<boolean> {
  if (typeof window === "undefined") return Promise.resolve(false);
  const existing = getStoredTokens();
  if (existing.accessToken || existing.refreshToken) {
    return Promise.resolve(true);
  }
  const channel = ensureAuthChannel();
  if (!channel) {
    return Promise.resolve(false);
  }
  return new Promise<boolean>((resolve) => {
    let settled = false;
    const finish = (found: boolean) => {
      if (settled) return;
      settled = true;
      sessionReceivedListeners.delete(onTokens);
      window.clearTimeout(timer);
      resolve(found);
    };
    const onTokens = () => finish(true);
    const timer = window.setTimeout(() => finish(false), timeoutMs);
    sessionReceivedListeners.add(onTokens);
    channel.postMessage({ type: "request_session" });
  });
}

let refreshPromise: Promise<JwtResponse | null> | null = null;

async function refreshAccessToken(): Promise<JwtResponse | null> {
  const { refreshToken } = getStoredTokens();
  if (!refreshToken) return null;

  if (!refreshPromise) {
    refreshPromise = (async () => {
      try {
        const res = await fetch(`${API_BASE_URL}/api/auth/refresh`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ refreshToken }),
        });
        if (!res.ok) {
          clearStoredTokens();
          return null;
        }
        const data = (await res.json()) as JwtResponse;
        setStoredTokens(data.accessToken, data.refreshToken);
        return data;
      } catch {
        clearStoredTokens();
        return null;
      } finally {
        refreshPromise = null;
      }
    })();
  }

  return refreshPromise;
}

async function parseErrorMessage(res: Response): Promise<string> {
  try {
    const contentType = res.headers.get("content-type") || "";
    if (contentType.includes("application/json")) {
      const data = (await res.json()) as Partial<ApiErrorResponse>;
      if (data.message) return data.message;
      if (data.error) return data.error;
    } else {
      const text = await res.text();
      if (text) return text;
    }
  } catch {
    // ignore parse errors
  }
  return `Request failed with status ${res.status}`;
}

export interface ApiFetchOptions extends RequestInit {
  skipAuth?: boolean;
  skipRefresh?: boolean;
}

async function fetchWithAuth(path: string, options: ApiFetchOptions = {}): Promise<Response> {
  const { skipAuth = false, skipRefresh = false, headers: customHeaders, ...rest } = options;

  const isFormData = typeof FormData !== "undefined" && rest.body instanceof FormData;
  const buildHeaders = (token: string | null): HeadersInit => ({
    ...(rest.body && !isFormData ? { "Content-Type": "application/json" } : {}),
    ...(token && !skipAuth ? { Authorization: `Bearer ${token}` } : {}),
    ...(customHeaders as Record<string, string>),
  });

  let { accessToken } = getStoredTokens();
  const { refreshToken } = getStoredTokens();
  if (!skipAuth && !skipRefresh && !accessToken && refreshToken) {
    const refreshed = await refreshAccessToken();
    accessToken = refreshed?.accessToken ?? null;
  }

  let res = await fetch(`${API_BASE_URL}${path}`, {
    ...rest,
    headers: buildHeaders(accessToken),
  });

  if (res.status === 401 && !skipAuth && !skipRefresh) {
    const refreshed = await refreshAccessToken();
    if (refreshed) {
      res = await fetch(`${API_BASE_URL}${path}`, {
        ...rest,
        headers: buildHeaders(refreshed.accessToken),
      });
    } else {
      notifyAuthExpired();
    }
  }

  if (!res.ok) {
    const msg = await parseErrorMessage(res);
    throw new ApiError(res.status, msg);
  }

  return res;
}

export async function apiFetch<T>(path: string, options: ApiFetchOptions = {}): Promise<T> {
  const res = await fetchWithAuth(path, options);

  if (res.status === 204) {
    return undefined as T;
  }

  const contentType = res.headers.get("content-type") || "";
  if (contentType.includes("application/json")) {
    return (await res.json()) as T;
  }
  return (await res.text()) as unknown as T;
}

export async function fetchAllPages<T>(basePath: string, pageSize = 200): Promise<T[]> {
  const items: T[] = [];
  const separator = basePath.includes("?") ? "&" : "?";
  for (let page = 0; page < 50; page++) {
    const res = await apiFetch<PageResponse<T>>(
      `${basePath}${separator}page=${page}&size=${pageSize}`
    );
    items.push(...res.content);
    if (res.last || res.content.length === 0 || page + 1 >= res.totalPages) {
      break;
    }
  }
  return items;
}

function extractFilename(res: Response, fallbackFilename: string): string {
  const disposition = res.headers.get("content-disposition");
  if (!disposition) return fallbackFilename;
  const match = /filename\*?=(?:UTF-8'')?"?([^";\n]+)"?/i.exec(disposition);
  return match?.[1] ? decodeURIComponent(match[1].trim()) : fallbackFilename;
}

export async function downloadFile(path: string, fallbackFilename: string): Promise<void> {
  const res = await fetchWithAuth(path, { method: "GET" });
  const blob = await res.blob();
  const filename = extractFilename(res, fallbackFilename);
  const url = window.URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => window.URL.revokeObjectURL(url), 1000);
}

export function resolveImageUrl(imageUrl?: string | null): string | null {
  if (!imageUrl) return null;
  if (
    imageUrl.startsWith("http://") ||
    imageUrl.startsWith("https://") ||
    imageUrl.startsWith("data:") ||
    imageUrl.startsWith("blob:")
  ) {
    return imageUrl;
  }
  return `${API_BASE_URL}${imageUrl.startsWith("/") ? "" : "/"}${imageUrl}`;
}

export async function uploadProductImage(productId: number, file: File): Promise<Product> {
  const formData = new FormData();
  formData.append("file", file);
  return apiFetch<Product>(`/api/products/${productId}/image`, {
    method: "POST",
    body: formData,
  });
}

export async function deleteProductImage(productId: number): Promise<Product> {
  return apiFetch<Product>(`/api/products/${productId}/image`, {
    method: "DELETE",
  });
}
