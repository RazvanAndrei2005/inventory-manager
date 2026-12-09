import type { Page, Route } from "@playwright/test";
import type {
  AdminAuditLog,
  AnalyticsSummary,
  Category,
  LowStockAlert,
  LowStockAlertSettings,
  Order,
  OrderStatus,
  Product,
  Role,
  StockMovement,
  TopProduct,
  UserResponse,
} from "../../src/types/api";

interface AccountRecord {
  user: UserResponse;
  password: string;
}

function paginate<T>(items: T[], url: URL) {
  const page = Number(url.searchParams.get("page") || "0");
  const size = Number(url.searchParams.get("size") || "10");
  const start = page * size;
  const content = items.slice(start, start + size);
  const totalPages = Math.max(1, Math.ceil(items.length / size));
  return {
    content,
    totalElements: items.length,
    totalPages,
    number: page,
    size,
    first: page === 0,
    last: page >= totalPages - 1,
  };
}

function json(route: Route, body: unknown, status = 200) {
  return route.fulfill({
    status,
    contentType: "application/json",
    headers: {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
      "Access-Control-Allow-Headers": "Authorization,Content-Type",
    },
    body: JSON.stringify(body),
  });
}

/**
 * Installs a stateful in-memory API mock for Playwright tests unless E2E_LIVE_BACKEND=true.
 */
export async function setupApi(page: Page): Promise<void> {
  if (process.env.E2E_LIVE_BACKEND === "true") {
    return;
  }

  const accounts: AccountRecord[] = [
    {
      user: { id: 1, username: "admin", email: "admin@inventory.local", role: "ROLE_ADMIN", enabled: true },
      password: "admin123",
    },
    {
      user: { id: 2, username: "manager", email: "manager@inventory.local", role: "ROLE_MANAGER", enabled: true },
      password: "manager123",
    },
    {
      user: { id: 3, username: "buyer", email: "buyer@inventory.local", role: "ROLE_USER", enabled: true },
      password: "user1234",
    },
  ];

  const categories: Category[] = [
    { id: 1, name: "Electronics", description: "Hardware & peripherals" },
    { id: 2, name: "Office", description: "Office supplies" },
  ];

  const products: Product[] = [
    {
      id: 1,
      name: "Mechanical Keyboard",
      sku: "SKU-KB-001",
      price: 120,
      stockQuantity: 10,
      category: categories[0],
    },
    {
      id: 2,
      name: "Ergonomic Mouse",
      sku: "SKU-MS-002",
      price: 65,
      stockQuantity: 4,
      category: categories[0],
    },
  ];

  const orders: Order[] = [];
  const stockMovements: StockMovement[] = [];
  const auditLogs: AdminAuditLog[] = [];
  const lowStockAlerts: LowStockAlert[] = [];
  const alertSettings: LowStockAlertSettings = {
    enabled: true,
    threshold: 5,
    maskedWebhookUrl: null,
    webhookConfigured: false,
    emailEnabled: true,
    emailScope: "ALL_USERS",
    emailProviderConfigured: false,
    emailProvider: "NONE",
    activeRecipientCount: accounts.filter((a) => a.user.enabled).length,
    updatedAt: new Date().toISOString(),
  };
  const productImages = new Map<number, { contentType: string; data: Buffer }>();
  let nextProductId = 3;
  let nextOrderId = 101;
  let nextItemId = 1;
  let nextAuditId = 1;
  let nextAlertId = 1;

  const tokenToUsername = new Map<string, string>();

  const resolveUser = (route: Route): UserResponse | null => {
    const auth = route.request().headers()["authorization"];
    if (!auth?.startsWith("Bearer ")) return null;
    const token = auth.slice("Bearer ".length);
    const username = tokenToUsername.get(token);
    if (!username) return null;
    return accounts.find((a) => a.user.username === username)?.user ?? null;
  };

  await page.route(
    (url) => url.pathname.startsWith("/api/"),
    async (route) => {
      const request = route.request();
      const url = new URL(request.url());
      const path = url.pathname;
      const method = request.method();

      if (method === "OPTIONS") {
        return route.fulfill({
          status: 204,
          headers: {
            "Access-Control-Allow-Origin": "*",
            "Access-Control-Allow-Methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
            "Access-Control-Allow-Headers": "Authorization,Content-Type",
          },
        });
      }

      if (path === "/api/auth/login" && method === "POST") {
        const body = request.postDataJSON() as { username?: string; password?: string };
        const record = accounts.find(
          (a) => a.user.username === body.username && a.password === body.password
        );
        if (!record) {
          return json(route, { status: 401, error: "Unauthorized", message: "Invalid username or password" }, 401);
        }
        if (!record.user.enabled) {
          return json(route, { status: 403, error: "Forbidden", message: "Account is disabled" }, 403);
        }
        const accessToken = `e2e-access-${record.user.username}-${Date.now()}`;
        const refreshToken = `e2e-refresh-${record.user.username}-${Date.now()}`;
        tokenToUsername.set(accessToken, record.user.username);
        tokenToUsername.set(refreshToken, record.user.username);
        return json(route, {
          accessToken,
          refreshToken,
          tokenType: "Bearer",
          expiresIn: 900_000,
          username: record.user.username,
          role: record.user.role,
        });
      }

      if (path === "/api/auth/refresh" && method === "POST") {
        const body = request.postDataJSON() as { refreshToken?: string };
        const username = body.refreshToken ? tokenToUsername.get(body.refreshToken) : undefined;
        const record = username ? accounts.find((a) => a.user.username === username) : undefined;
        if (!record || !body.refreshToken) {
          return json(route, { status: 401, error: "Unauthorized", message: "Invalid refresh token" }, 401);
        }
        tokenToUsername.delete(body.refreshToken);
        const accessToken = `e2e-access-${record.user.username}-${Date.now()}`;
        const refreshToken = `e2e-refresh-${record.user.username}-${Date.now()}`;
        tokenToUsername.set(accessToken, record.user.username);
        tokenToUsername.set(refreshToken, record.user.username);
        return json(route, {
          accessToken,
          refreshToken,
          tokenType: "Bearer",
          expiresIn: 900_000,
          username: record.user.username,
          role: record.user.role,
        });
      }

      if (path === "/api/auth/logout" && method === "POST") {
        const auth = request.headers()["authorization"];
        if (auth?.startsWith("Bearer ")) {
          tokenToUsername.delete(auth.slice("Bearer ".length));
        }
        const body = request.postDataJSON() as { refreshToken?: string };
        if (body?.refreshToken) {
          tokenToUsername.delete(body.refreshToken);
        }
        return route.fulfill({ status: 204 });
      }

      // Public product image endpoint (matches SecurityConfig permitAll for browser <img> tags)
      const publicImageMatch = /^\/api\/products\/(\d+)\/image$/.exec(path);
      if (publicImageMatch && method === "GET") {
        const productId = Number(publicImageMatch[1]);
        const stored = productImages.get(productId);
        if (!stored) {
          return json(route, { status: 404, message: "No image found" }, 404);
        }
        return route.fulfill({
          status: 200,
          contentType: stored.contentType,
          headers: {
            "Access-Control-Allow-Origin": "*",
            "Cache-Control": "public, max-age=31536000, immutable",
          },
          body: stored.data,
        });
      }

      const actor = resolveUser(route);
      if (!actor) {
        return json(route, { status: 401, error: "Unauthorized", message: "Authentication required" }, 401);
      }

      if (path === "/api/users/me" && method === "GET") {
        return json(route, actor);
      }

      if (path === "/api/categories" && method === "GET") {
        return json(route, paginate(categories, url));
      }

      if (path === "/api/products/low-stock" && method === "GET") {
        const threshold = Number(url.searchParams.get("threshold") || "5");
        return json(route, products.filter((p) => p.stockQuantity <= threshold));
      }

      if (path === "/api/products" && method === "GET") {
        const nameQ = (url.searchParams.get("name") || "").toLowerCase();
        const skuQ = url.searchParams.get("sku") || "";
        const categoryQ = url.searchParams.get("categoryId") || "";
        const filtered = products.filter((p) => {
          if (nameQ && !p.name.toLowerCase().includes(nameQ)) return false;
          if (skuQ && p.sku !== skuQ) return false;
          if (categoryQ && String(p.category?.id ?? "") !== categoryQ) return false;
          return true;
        });
        return json(route, paginate(filtered, url));
      }

      if (path === "/api/products" && method === "POST") {
        const body = request.postDataJSON() as {
          name: string;
          sku: string;
          price: number;
          stockQuantity: number;
          categoryId: number;
        };
        const category = categories.find((c) => c.id === Number(body.categoryId)) ?? categories[0];
        const created: Product = {
          id: nextProductId++,
          name: body.name,
          sku: body.sku,
          price: Number(body.price),
          stockQuantity: Number(body.stockQuantity),
          category,
        };
        products.push(created);
        return json(route, created, 201);
      }

      const productMatch = /^\/api\/products\/(\d+)$/.exec(path);
      if (productMatch && method === "PUT") {
        const productId = Number(productMatch[1]);
        const existing = products.find((p) => p.id === productId);
        if (!existing) {
          return json(route, { status: 404, message: "Product not found" }, 404);
        }
        const body = request.postDataJSON() as {
          name: string;
          sku: string;
          price: number;
          stockQuantity: number;
          categoryId: number;
        };
        existing.name = body.name;
        existing.sku = body.sku;
        existing.price = Number(body.price);
        existing.stockQuantity = Number(body.stockQuantity);
        existing.category = categories.find((c) => c.id === Number(body.categoryId)) ?? existing.category;
        return json(route, existing);
      }

      const authImageMatch = /^\/api\/products\/(\d+)\/image$/.exec(path);
      if (authImageMatch && method === "POST") {
        const productId = Number(authImageMatch[1]);
        const existing = products.find((p) => p.id === productId);
        if (!existing) {
          return json(route, { status: 404, message: "Product not found" }, 404);
        }
        // Valid 1x1 indigo PNG
        const pngBase64 =
          "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
        productImages.set(productId, {
          contentType: "image/png",
          data: Buffer.from(pngBase64, "base64"),
        });
        existing.imageUrl = `/api/products/${productId}/image?v=${Date.now()}`;
        return json(route, existing);
      }

      if (authImageMatch && method === "DELETE") {
        const productId = Number(authImageMatch[1]);
        const existing = products.find((p) => p.id === productId);
        if (!existing) {
          return json(route, { status: 404, message: "Product not found" }, 404);
        }
        productImages.delete(productId);
        existing.imageUrl = null;
        return json(route, existing);
      }

      if ((path === "/api/orders" || path === "/api/orders/my") && method === "GET") {
        const statusQ = url.searchParams.get("status") || "";
        const filtered = orders
          .filter((o) => (path === "/api/orders/my" ? o.userId === actor.id : true))
          .filter((o) => (statusQ ? o.status === statusQ : true));
        return json(route, paginate(filtered, url));
      }

      if (path === "/api/orders" && method === "POST") {
        const body = request.postDataJSON() as {
          items: Array<{ productId: number; quantity: number }>;
        };
        const now = new Date().toISOString();
        const orderItems = body.items.map((reqItem) => {
          const product = products.find((p) => p.id === Number(reqItem.productId));
          if (!product) {
            throw new Error(`Product ${reqItem.productId} not found`);
          }
          const qty = Number(reqItem.quantity);
          const previousQty = product.stockQuantity;
          product.stockQuantity -= qty;
          if (alertSettings.enabled && previousQty > alertSettings.threshold && product.stockQuantity <= alertSettings.threshold) {
            lowStockAlerts.unshift({
              id: nextAlertId++,
              productId: product.id,
              productName: product.name,
              productSku: product.sku,
              previousQuantity: previousQty,
              currentQuantity: product.stockQuantity,
              threshold: alertSettings.threshold,
              triggerType: "SALE",
              reason: `Order #${nextOrderId}`,
              deliveryStatus: alertSettings.webhookConfigured ? "SENT" : "LOGGED",
              httpStatus: alertSettings.webhookConfigured ? 200 : null,
              errorMessage: null,
              emailStatus: alertSettings.emailEnabled && alertSettings.emailProviderConfigured ? "SENT" : "SKIPPED",
              emailRecipientCount: alertSettings.emailEnabled && alertSettings.emailProviderConfigured ? alertSettings.activeRecipientCount ?? 0 : 0,
              emailErrorMessage: null,
              createdAt: now,
            });
          }
          return {
            id: nextItemId++,
            productId: product.id,
            productName: product.name,
            productSku: product.sku,
            quantity: qty,
            unitPrice: product.price,
            lineTotal: Number((product.price * qty).toFixed(2)),
            productImageUrl: product.imageUrl ?? null,
          };
        });
        const totalAmount = orderItems.reduce((sum, item) => sum + item.lineTotal, 0);
        const created: Order = {
          id: nextOrderId++,
          userId: actor.id,
          username: actor.username,
          status: "PENDING",
          totalAmount: Number(totalAmount.toFixed(2)),
          items: orderItems,
          createdAt: now,
          updatedAt: now,
        };
        orders.unshift(created);
        return json(route, created, 201);
      }

      const cancelMatch = /^\/api\/orders\/(\d+)\/cancel$/.exec(path);
      if (cancelMatch && method === "POST") {
        const orderId = Number(cancelMatch[1]);
        const order = orders.find((o) => o.id === orderId);
        if (!order) {
          return json(route, { status: 404, message: "Order not found" }, 404);
        }
        if (order.status !== "CANCELLED") {
          order.status = "CANCELLED";
          order.updatedAt = new Date().toISOString();
          for (const item of order.items) {
            const product = products.find((p) => p.id === item.productId);
            if (product) {
              product.stockQuantity += item.quantity;
            }
          }
        }
        return json(route, order);
      }

      if (path === "/api/stock-movements" && method === "GET") {
        return json(route, paginate(stockMovements, url));
      }

      if (path === "/api/admin/users" && method === "GET") {
        return json(route, paginate(accounts.map((a) => a.user), url));
      }

      const roleMatch = /^\/api\/admin\/users\/(\d+)\/role$/.exec(path);
      if (roleMatch && method === "PATCH") {
        const targetId = Number(roleMatch[1]);
        const target = accounts.find((a) => a.user.id === targetId)?.user;
        if (!target) return json(route, { status: 404, message: "User not found" }, 404);
        const body = request.postDataJSON() as { role: Role };
        const previous = target.role;
        target.role = body.role;
        auditLogs.unshift({
          id: nextAuditId++,
          action: "ROLE_CHANGED",
          actorId: actor.id,
          actorUsername: actor.username,
          targetUserId: target.id,
          targetUsername: target.username,
          previousValue: previous,
          newValue: body.role,
          createdAt: new Date().toISOString(),
        });
        return json(route, target);
      }

      const statusMatch = /^\/api\/admin\/users\/(\d+)\/status$/.exec(path);
      if (statusMatch && method === "PATCH") {
        const targetId = Number(statusMatch[1]);
        const target = accounts.find((a) => a.user.id === targetId)?.user;
        if (!target) return json(route, { status: 404, message: "User not found" }, 404);
        const body = request.postDataJSON() as { enabled: boolean };
        const previous = target.enabled;
        target.enabled = body.enabled;
        auditLogs.unshift({
          id: nextAuditId++,
          action: "STATUS_CHANGED",
          actorId: actor.id,
          actorUsername: actor.username,
          targetUserId: target.id,
          targetUsername: target.username,
          previousValue: String(previous),
          newValue: String(body.enabled),
          createdAt: new Date().toISOString(),
        });
        return json(route, target);
      }

      if (path === "/api/admin/audit-logs" && method === "GET") {
        const actionQ = url.searchParams.get("action") || "";
        const filtered = auditLogs.filter((l) => (actionQ ? l.action === actionQ : true));
        return json(route, paginate(filtered, url));
      }

      if (path === "/api/alerts" && method === "GET") {
        return json(route, paginate(lowStockAlerts, url));
      }

      if (path === "/api/alerts/settings" && method === "GET") {
        return json(route, alertSettings);
      }

      if (path === "/api/alerts/settings" && method === "PUT") {
        const body = request.postDataJSON() as {
          enabled: boolean;
          threshold: number;
          webhookUrl?: string | null;
          clearWebhook?: boolean;
          emailEnabled?: boolean;
          emailScope?: "ALL_USERS" | "STAFF";
        };
        alertSettings.enabled = body.enabled;
        alertSettings.threshold = Number(body.threshold);
        if (body.clearWebhook) {
          alertSettings.maskedWebhookUrl = null;
          alertSettings.webhookConfigured = false;
        } else if (body.webhookUrl && body.webhookUrl.trim()) {
          const parsed = new URL(body.webhookUrl.trim());
          const tail = parsed.pathname.slice(-4);
          alertSettings.maskedWebhookUrl = `${parsed.protocol}//${parsed.host}/••••${tail}`;
          alertSettings.webhookConfigured = true;
        }
        if (typeof body.emailEnabled === "boolean") {
          alertSettings.emailEnabled = body.emailEnabled;
        }
        if (body.emailScope) {
          alertSettings.emailScope = body.emailScope;
        }
        alertSettings.activeRecipientCount = accounts.filter(
          (a) =>
            a.user.enabled &&
            (alertSettings.emailScope === "ALL_USERS" ||
              a.user.role === "ROLE_ADMIN" ||
              a.user.role === "ROLE_MANAGER")
        ).length;
        alertSettings.updatedAt = new Date().toISOString();
        return json(route, alertSettings);
      }

      if (path === "/api/alerts/test" && method === "POST") {
        const created: LowStockAlert = {
          id: nextAlertId++,
          productId: null,
          productName: "Test Product",
          productSku: "SKU-ALERT-TEST",
          previousQuantity: alertSettings.threshold + 3,
          currentQuantity: alertSettings.threshold,
          threshold: alertSettings.threshold,
          triggerType: "TEST",
          reason: "Manual test alert",
          deliveryStatus: alertSettings.webhookConfigured ? "SENT" : "LOGGED",
          httpStatus: alertSettings.webhookConfigured ? 200 : null,
          errorMessage: null,
          emailStatus: alertSettings.emailEnabled && alertSettings.emailProviderConfigured ? "SENT" : "SKIPPED",
          emailRecipientCount: alertSettings.emailEnabled && alertSettings.emailProviderConfigured ? alertSettings.activeRecipientCount ?? 0 : 0,
          emailErrorMessage: null,
          createdAt: new Date().toISOString(),
        };
        lowStockAlerts.unshift(created);
        return json(route, created);
      }

      if (path === "/api/analytics/summary" && method === "GET") {
        const isPrivileged = actor.role === "ROLE_ADMIN" || actor.role === "ROLE_MANAGER";
        const requestedScope = url.searchParams.get("scope");
        const scope: "store" | "my" =
          requestedScope === "store" || requestedScope === "my"
            ? requestedScope
            : isPrivileged
              ? "store"
              : "my";
        if (scope === "store" && !isPrivileged) {
          return json(route, { status: 403, message: "Access denied" }, 403);
        }

        const days = Number(url.searchParams.get("days") || "14");
        const scopedOrders = scope === "store" ? orders : orders.filter((o) => o.userId === actor.id);
        const activeOrders = scopedOrders.filter((o) => o.status !== "CANCELLED");

        const inventoryValue = Number(
          products.reduce((sum, p) => sum + p.price * p.stockQuantity, 0).toFixed(2)
        );
        const totalStockUnits = products.reduce((sum, p) => sum + p.stockQuantity, 0);
        const lowStockCount = products.filter((p) => p.stockQuantity <= 5).length;
        const totalRevenue = Number(
          activeOrders.reduce((sum, o) => sum + o.totalAmount, 0).toFixed(2)
        );

        const today = new Date();
        const dailyRevenue = Array.from({ length: days }, (_, idx) => {
          const d = new Date(
            Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate() - (days - 1 - idx))
          );
          const dateStr = d.toISOString().slice(0, 10);
          const dayOrders = activeOrders.filter((o) => o.createdAt.slice(0, 10) === dateStr);
          const rev = Number(dayOrders.reduce((sum, o) => sum + o.totalAmount, 0).toFixed(2));
          return { date: dateStr, revenue: rev, orderCount: dayOrders.length };
        });

        const windowRevenue = Number(
          dailyRevenue.reduce((sum, p) => sum + p.revenue, 0).toFixed(2)
        );

        const allStatuses: OrderStatus[] = [
          "PENDING",
          "CONFIRMED",
          "SHIPPED",
          "DELIVERED",
          "CANCELLED",
        ];
        const ordersByStatus = allStatuses.map((status) => ({
          status,
          count: scopedOrders.filter((o) => o.status === status).length,
        }));

        const productAgg = new Map<number, TopProduct>();
        for (const order of activeOrders) {
          for (const item of order.items) {
            const existing = productAgg.get(item.productId);
            if (existing) {
              existing.unitsSold += item.quantity;
              existing.revenue = Number((existing.revenue + item.lineTotal).toFixed(2));
            } else {
              productAgg.set(item.productId, {
                productId: item.productId,
                productName: item.productName,
                productSku: item.productSku,
                unitsSold: item.quantity,
                revenue: Number(item.lineTotal.toFixed(2)),
              });
            }
          }
        }
        const topProducts = Array.from(productAgg.values())
          .sort((a, b) => b.unitsSold - a.unitsSold || b.revenue - a.revenue)
          .slice(0, 5);

        const body: AnalyticsSummary = {
          scope,
          days,
          totalProducts: products.length,
          totalCategories: categories.length,
          totalStockUnits,
          inventoryValue,
          lowStockCount,
          totalOrders: scopedOrders.length,
          totalRevenue,
          windowRevenue,
          dailyRevenue,
          ordersByStatus,
          topProducts,
        };
        return json(route, body);
      }

      return json(route, { status: 404, message: `Unhandled route: ${method} ${path}` }, 404);
    }
  );
}
