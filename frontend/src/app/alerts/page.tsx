"use client";

import React, { useCallback, useEffect, useState } from "react";
import { Bell, CheckCircle2, RefreshCw, Save, Send, ShieldAlert, Trash2 } from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { useAuth } from "@/context/AuthContext";
import { ApiError, apiFetch } from "@/lib/api";
import type {
  AlertDeliveryStatus,
  EmailDeliveryStatus,
  EmailRecipientScope,
  LowStockAlert,
  LowStockAlertSettings,
  PageResponse,
} from "@/types/api";

const STATUS_STYLES: Record<AlertDeliveryStatus, string> = {
  SENT: "bg-emerald-500/20 text-emerald-300 border-emerald-500/30",
  LOGGED: "bg-sky-500/20 text-sky-300 border-sky-500/30",
  FAILED: "bg-red-500/20 text-red-300 border-red-500/30",
};

const EMAIL_STATUS_STYLES: Record<EmailDeliveryStatus, string> = {
  SENT: "bg-emerald-500/20 text-emerald-300 border-emerald-500/30",
  SKIPPED: "bg-slate-800 text-slate-300 border-slate-700",
  FAILED: "bg-red-500/20 text-red-300 border-red-500/30",
};

export default function AlertsPage() {
  const { isAdmin, isManagerOrAdmin } = useAuth();
  const [alerts, setAlerts] = useState<PageResponse<LowStockAlert> | null>(null);
  const [page, setPage] = useState(0);
  const [enabled, setEnabled] = useState(true);
  const [threshold, setThreshold] = useState("5");
  const [webhookInput, setWebhookInput] = useState("");
  const [maskedWebhookUrl, setMaskedWebhookUrl] = useState<string | null>(null);
  const [webhookConfigured, setWebhookConfigured] = useState(false);
  const [emailEnabled, setEmailEnabled] = useState(true);
  const [emailScope, setEmailScope] = useState<EmailRecipientScope>("ALL_USERS");
  const [emailProviderConfigured, setEmailProviderConfigured] = useState(false);
  const [emailProvider, setEmailProvider] = useState("NONE");
  const [activeRecipientCount, setActiveRecipientCount] = useState(0);

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [testing, setTesting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadAlerts = useCallback(async () => {
    if (!isManagerOrAdmin) return;
    setLoading(true);
    setError(null);
    try {
      const res = await apiFetch<PageResponse<LowStockAlert>>(`/api/alerts?page=${page}&size=15`);
      setAlerts(res);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to load low-stock alerts");
    } finally {
      setLoading(false);
    }
  }, [isManagerOrAdmin, page]);

  const applySettingsResponse = (res: LowStockAlertSettings) => {
    setEnabled(res.enabled);
    setThreshold(String(res.threshold));
    setWebhookInput("");
    setMaskedWebhookUrl(res.maskedWebhookUrl ?? null);
    setWebhookConfigured(res.webhookConfigured);
    setEmailEnabled(res.emailEnabled ?? true);
    setEmailScope(res.emailScope ?? "ALL_USERS");
    setEmailProviderConfigured(res.emailProviderConfigured ?? false);
    setEmailProvider(res.emailProvider ?? "NONE");
    setActiveRecipientCount(res.activeRecipientCount ?? 0);
  };

  const loadSettings = useCallback(async () => {
    if (!isManagerOrAdmin) return;
    try {
      const res = await apiFetch<LowStockAlertSettings>("/api/alerts/settings");
      applySettingsResponse(res);
    } catch {
      // keep defaults on transient error
    }
  }, [isManagerOrAdmin]);

  useEffect(() => {
    queueMicrotask(() => {
      void loadAlerts();
    });
  }, [loadAlerts]);

  useEffect(() => {
    queueMicrotask(() => {
      void loadSettings();
    });
  }, [loadSettings]);

  const saveSettingsPayload = async (clearWebhook: boolean) => {
    if (!isAdmin) return;
    setSaving(true);
    setError(null);
    setNotice(null);
    try {
      const res = await apiFetch<LowStockAlertSettings>("/api/alerts/settings", {
        method: "PUT",
        body: JSON.stringify({
          enabled,
          threshold: Number(threshold),
          webhookUrl: clearWebhook ? null : webhookInput.trim() || null,
          clearWebhook,
          emailEnabled,
          emailScope,
        }),
      });
      applySettingsResponse(res);
      setNotice(clearWebhook ? "Saved webhook removed." : "Low-stock alert settings saved.");
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to save alert settings");
    } finally {
      setSaving(false);
    }
  };

  const handleSaveSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    await saveSettingsPayload(false);
  };

  const handleSendTest = async () => {
    setTesting(true);
    setError(null);
    setNotice(null);
    try {
      const created = await apiFetch<LowStockAlert>("/api/alerts/test", { method: "POST" });
      const webhookMsg =
        created.deliveryStatus === "SENT"
          ? `Webhook delivered (HTTP ${created.httpStatus ?? 200})`
          : created.deliveryStatus === "FAILED"
            ? `Webhook failed: ${created.errorMessage ?? "unknown error"}`
            : "Webhook logged locally";
      const emailMsg =
        created.emailStatus === "SENT"
          ? `Email sent to ${created.emailRecipientCount ?? 0} account(s)`
          : created.emailStatus === "FAILED"
            ? `Email failed: ${created.emailErrorMessage ?? "unknown error"}`
            : "Email skipped (configure BREVO_API_KEY, RESEND_API_KEY, or SMTP_HOST on Render)";
      setNotice(`Test alert recorded — ${webhookMsg} · ${emailMsg}.`);
      setPage(0);
      await loadAlerts();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to trigger test alert");
    } finally {
      setTesting(false);
    }
  };

  return (
    <AppShell>
      {!isManagerOrAdmin ? (
        <div className="rounded-xl border border-red-500/30 bg-red-500/10 p-6 text-sm text-red-300">
          Access denied. Low-stock alerts are restricted to ADMIN and MANAGER roles.
        </div>
      ) : (
        <div className="space-y-6">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div>
              <h1 className="text-2xl font-bold text-white flex items-center gap-2.5">
                <Bell className="h-6 w-6 text-amber-400" />
                Low-Stock Alerts & Webhooks
              </h1>
              <p className="text-sm text-slate-400">
                Event-driven notifications triggered asynchronously after stock commits below threshold.
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => void loadAlerts()}
                className="inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-slate-900 hover:bg-slate-800 px-3.5 py-2 text-sm font-semibold text-slate-200 transition cursor-pointer"
              >
                <RefreshCw className="h-4 w-4" />
                Refresh
              </button>
              <button
                type="button"
                onClick={() => void handleSendTest()}
                disabled={testing}
                className="inline-flex items-center gap-2 rounded-lg bg-amber-600 hover:bg-amber-500 px-4 py-2 text-sm font-semibold text-white transition cursor-pointer disabled:opacity-50"
              >
                <Send className="h-4 w-4" />
                {testing ? "Sending..." : "Send Test Alert"}
              </button>
            </div>
          </div>

          {error && (
            <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-300">
              {error}
            </div>
          )}

          {notice && (
            <div className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-4 py-3 text-sm text-emerald-300 flex items-center gap-2">
              <CheckCircle2 className="h-4 w-4 shrink-0" />
              <span>{notice}</span>
            </div>
          )}

          <form
            onSubmit={handleSaveSettings}
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 space-y-4"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="font-semibold text-white">Alert Rules & Webhook Delivery</h2>
                <p className="text-xs text-slate-400">
                  Compatible with Slack, Discord, and generic JSON HTTP webhooks.{" "}
                  {!isAdmin && "(Admin role required to edit settings.)"}
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <span
                  className={`text-xs font-semibold px-2.5 py-1 rounded-full border ${
                    webhookConfigured
                      ? "bg-emerald-500/20 text-emerald-300 border-emerald-500/30"
                      : "bg-slate-800 text-slate-300 border-slate-700"
                  }`}
                >
                  {webhookConfigured
                    ? `Webhook Active (${maskedWebhookUrl ?? "masked"})`
                    : "Webhook: Log Only"}
                </span>
                <span
                  className={`text-xs font-semibold px-2.5 py-1 rounded-full border ${
                    emailProviderConfigured
                      ? "bg-emerald-500/20 text-emerald-300 border-emerald-500/30"
                      : "bg-amber-500/20 text-amber-300 border-amber-500/30"
                  }`}
                >
                  {emailProviderConfigured
                    ? `${emailProvider} Ready (${activeRecipientCount} ${activeRecipientCount === 1 ? "account" : "accounts"})`
                    : `Mail Key Not Set (${activeRecipientCount} ${activeRecipientCount === 1 ? "recipient" : "recipients"})`}
                </span>
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-12 gap-4 items-end">
              <div className="md:col-span-3">
                <label className="flex items-center gap-2.5 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-200 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={enabled}
                    disabled={!isAdmin}
                    onChange={(e) => setEnabled(e.target.checked)}
                    className="h-4 w-4 accent-indigo-600"
                  />
                  <span>Alerts Enabled</span>
                </label>
              </div>

              <div className="md:col-span-3">
                <label className="block text-xs font-medium text-slate-300 mb-1">
                  Low-Stock Threshold
                </label>
                <input
                  type="number"
                  min="0"
                  max="10000"
                  required
                  disabled={!isAdmin}
                  value={threshold}
                  onChange={(e) => setThreshold(e.target.value)}
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white disabled:opacity-60"
                />
              </div>

              <div className="md:col-span-4">
                <div className="flex items-center justify-between mb-1">
                  <label className="block text-xs font-medium text-slate-300">
                    {webhookConfigured ? "Replace Webhook URL (Secret Masked)" : "Webhook URL (Optional)"}
                  </label>
                  {isAdmin && webhookConfigured && (
                    <button
                      type="button"
                      disabled={saving}
                      onClick={() => void saveSettingsPayload(true)}
                      className="inline-flex items-center gap-1 text-[11px] font-medium text-red-400 hover:text-red-300 cursor-pointer"
                    >
                      <Trash2 className="h-3 w-3" />
                      Remove Webhook
                    </button>
                  )}
                </div>
                <input
                  type="password"
                  autoComplete="off"
                  disabled={!isAdmin}
                  value={webhookInput}
                  onChange={(e) => setWebhookInput(e.target.value)}
                  placeholder={
                    webhookConfigured && maskedWebhookUrl
                      ? `Saved: ${maskedWebhookUrl} (paste new URL to replace)`
                      : "https://discord.com/api/webhooks/..."
                  }
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white placeholder-slate-500 disabled:opacity-60"
                />
              </div>

              <div className="md:col-span-2">
                {isAdmin && (
                  <button
                    type="submit"
                    disabled={saving}
                    className="w-full inline-flex items-center justify-center gap-2 rounded-lg bg-indigo-600 hover:bg-indigo-500 px-4 py-2 text-sm font-semibold text-white transition cursor-pointer disabled:opacity-50"
                  >
                    <Save className="h-4 w-4" />
                    {saving ? "Saving..." : "Save Settings"}
                  </button>
                )}
              </div>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-12 gap-4 pt-2 border-t border-slate-800/80 items-end">
              <div className="md:col-span-4">
                <label className="flex items-center gap-2.5 rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-slate-200 cursor-pointer">
                  <input
                    type="checkbox"
                    checked={emailEnabled}
                    disabled={!isAdmin}
                    onChange={(e) => setEmailEnabled(e.target.checked)}
                    className="h-4 w-4 accent-indigo-600"
                  />
                  <span>Send Email to Account Emails</span>
                </label>
              </div>

              <div className="md:col-span-4">
                <label className="block text-xs font-medium text-slate-300 mb-1">
                  Email Recipients
                </label>
                <select
                  aria-label="Email Recipients"
                  disabled={!isAdmin || !emailEnabled}
                  value={emailScope}
                  onChange={(e) => setEmailScope(e.target.value as EmailRecipientScope)}
                  className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-sm text-white disabled:opacity-60"
                >
                  <option value="ALL_USERS">All Enabled Accounts</option>
                  <option value="STAFF">Staff Only (Admin &amp; Manager)</option>
                </select>
              </div>

              <div className="md:col-span-4 text-xs text-slate-400">
                Sends individual notifications to each enabled account&apos;s login email. Configure{" "}
                <code className="text-slate-300">BREVO_API_KEY</code> +{" "}
                <code className="text-slate-300">MAIL_FROM</code> (works with any Gmail address, no domain needed) on Render.
              </div>
            </div>
          </form>

          <div className="rounded-xl border border-slate-800 bg-slate-900/70 overflow-hidden">
            <div className="px-5 py-4 border-b border-slate-800 flex items-center justify-between">
              <h2 className="font-semibold text-white flex items-center gap-2">
                <ShieldAlert className="h-4 w-4 text-amber-400" />
                Alert Delivery History
              </h2>
              <span className="text-xs text-slate-400">
                {alerts ? `${alerts.totalElements} recorded` : ""}
              </span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-slate-900 text-slate-400 text-xs uppercase">
                  <tr>
                    <th className="px-5 py-3">Product</th>
                    <th className="px-5 py-3">Stock Drop</th>
                    <th className="px-5 py-3">Trigger</th>
                    <th className="px-5 py-3">Reason</th>
                    <th className="px-5 py-3">Webhook</th>
                    <th className="px-5 py-3">Email</th>
                    <th className="px-5 py-3">Date</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800">
                  {loading ? (
                    <tr>
                      <td colSpan={7} className="px-5 py-8 text-center text-slate-400">
                        Loading alerts...
                      </td>
                    </tr>
                  ) : !alerts || alerts.content.length === 0 ? (
                    <tr>
                      <td colSpan={7} className="px-5 py-8 text-center text-slate-400">
                        No low-stock alerts recorded yet.
                      </td>
                    </tr>
                  ) : (
                    alerts.content.map((a) => (
                      <tr key={a.id} className="hover:bg-slate-800/40">
                        <td className="px-5 py-3.5">
                          <div className="font-medium text-white">{a.productName}</div>
                          <div className="font-mono text-xs text-slate-400">{a.productSku}</div>
                        </td>
                        <td className="px-5 py-3.5 font-mono text-xs">
                          <span className="text-slate-300">{a.previousQuantity}</span>
                          <span className="mx-1.5 text-slate-500">&rarr;</span>
                          <span className="text-amber-300 font-semibold">{a.currentQuantity}</span>
                          <span className="ml-1.5 text-slate-500">(≤ {a.threshold})</span>
                        </td>
                        <td className="px-5 py-3.5 text-xs font-semibold text-slate-200">
                          {a.triggerType}
                        </td>
                        <td className="px-5 py-3.5 text-xs text-slate-300">{a.reason ?? "—"}</td>
                        <td className="px-5 py-3.5">
                          <span
                            title={a.errorMessage ?? undefined}
                            className={`text-xs font-semibold px-2.5 py-0.5 rounded-full border ${STATUS_STYLES[a.deliveryStatus]}`}
                          >
                            {a.deliveryStatus}
                            {a.httpStatus ? ` (${a.httpStatus})` : ""}
                          </span>
                        </td>
                        <td className="px-5 py-3.5">
                          <span
                            title={a.emailErrorMessage ?? undefined}
                            className={`text-xs font-semibold px-2.5 py-0.5 rounded-full border ${
                              EMAIL_STATUS_STYLES[a.emailStatus ?? "SKIPPED"]
                            }`}
                          >
                            {a.emailStatus ?? "SKIPPED"}
                            {a.emailStatus === "SENT" && a.emailRecipientCount
                              ? ` (${a.emailRecipientCount})`
                              : ""}
                          </span>
                        </td>
                        <td className="px-5 py-3.5 text-xs text-slate-400">
                          {new Date(a.createdAt).toLocaleString()}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>

            {alerts && alerts.totalPages > 1 && (
              <div className="px-5 py-3 border-t border-slate-800 flex items-center justify-between text-xs text-slate-400">
                <span>
                  Page {alerts.number + 1} of {alerts.totalPages}
                </span>
                <div className="space-x-2">
                  <button
                    disabled={alerts.first}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    className="px-3 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 cursor-pointer"
                  >
                    Previous
                  </button>
                  <button
                    disabled={alerts.last}
                    onClick={() => setPage((p) => p + 1)}
                    className="px-3 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 cursor-pointer"
                  >
                    Next
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      )}
    </AppShell>
  );
}
