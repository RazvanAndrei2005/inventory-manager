"use client";

import React, { useCallback, useEffect, useState } from "react";
import { AppShell } from "@/components/AppShell";
import { useAuth } from "@/context/AuthContext";
import { ApiError, apiFetch } from "@/lib/api";
import type { AdminActionType, AdminAuditLog, PageResponse, Role, UserResponse } from "@/types/api";

const ACTION_STYLES: Record<AdminActionType, string> = {
  ROLE_CHANGED: "bg-indigo-500/20 text-indigo-300 border-indigo-500/30",
  STATUS_CHANGED: "bg-amber-500/20 text-amber-300 border-amber-500/30",
};

export default function AdminUsersPage() {
  const { user: currentUser, isAdmin } = useAuth();
  const [data, setData] = useState<PageResponse<UserResponse> | null>(null);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [auditData, setAuditData] = useState<PageResponse<AdminAuditLog> | null>(null);
  const [auditPage, setAuditPage] = useState(0);
  const [actionFilter, setActionFilter] = useState<string>("");
  const [auditLoading, setAuditLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    if (!isAdmin) return;
    setLoading(true);
    setError(null);
    try {
      const res = await apiFetch<PageResponse<UserResponse>>(`/api/admin/users?page=${page}&size=10&sort=username,asc`);
      setData(res);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to load users");
    } finally {
      setLoading(false);
    }
  }, [isAdmin, page]);

  const loadAuditLogs = useCallback(async () => {
    if (!isAdmin) return;
    setAuditLoading(true);
    try {
      const params = new URLSearchParams({
        page: String(auditPage),
        size: "10",
        sort: "createdAt,desc",
      });
      if (actionFilter) params.set("action", actionFilter);
      const res = await apiFetch<PageResponse<AdminAuditLog>>(`/api/admin/audit-logs?${params.toString()}`);
      setAuditData(res);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to load admin audit logs");
    } finally {
      setAuditLoading(false);
    }
  }, [isAdmin, auditPage, actionFilter]);

  useEffect(() => {
    queueMicrotask(() => {
      void load();
    });
  }, [load]);

  useEffect(() => {
    queueMicrotask(() => {
      void loadAuditLogs();
    });
  }, [loadAuditLogs]);

  const handleRoleChange = async (target: UserResponse, role: Role) => {
    setError(null);
    try {
      await apiFetch<UserResponse>(`/api/admin/users/${target.id}/role`, {
        method: "PATCH",
        body: JSON.stringify({ role }),
      });
      await Promise.all([load(), loadAuditLogs()]);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to update role");
    }
  };

  const handleToggleStatus = async (target: UserResponse) => {
    setError(null);
    try {
      await apiFetch<UserResponse>(`/api/admin/users/${target.id}/status`, {
        method: "PATCH",
        body: JSON.stringify({ enabled: !target.enabled }),
      });
      await Promise.all([load(), loadAuditLogs()]);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : "Failed to update status");
    }
  };

  return (
    <AppShell>
      {!isAdmin ? (
        <div className="rounded-xl border border-red-500/30 bg-red-500/10 p-6 text-sm text-red-300">
          Access denied. User administration is restricted to ADMIN role.
        </div>
      ) : (
        <div className="space-y-6">
          <div>
            <h1 className="text-2xl font-bold text-white">User Management</h1>
            <p className="text-sm text-slate-400">
              Manage user roles and account status (disabling a user revokes their active tokens).
            </p>
          </div>

          {error && (
            <div className="rounded-lg border border-red-500/40 bg-red-500/10 px-4 py-3 text-sm text-red-300">
              {error}
            </div>
          )}

          <div className="rounded-xl border border-slate-800 bg-slate-900/70 overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-sm text-left">
                <thead className="bg-slate-900 text-slate-400 text-xs uppercase">
                  <tr>
                    <th className="px-5 py-3">ID</th>
                    <th className="px-5 py-3">Username</th>
                    <th className="px-5 py-3">Email</th>
                    <th className="px-5 py-3">Role</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800">
                  {loading ? (
                    <tr>
                      <td colSpan={6} className="px-5 py-8 text-center text-slate-400">
                        Loading users...
                      </td>
                    </tr>
                  ) : !data || data.content.length === 0 ? (
                    <tr>
                      <td colSpan={6} className="px-5 py-8 text-center text-slate-400">
                        No users found.
                      </td>
                    </tr>
                  ) : (
                    data.content.map((u) => {
                      const isSelf = currentUser?.id === u.id;
                      return (
                        <tr key={u.id} className="hover:bg-slate-800/40">
                          <td className="px-5 py-3.5 text-slate-400">#{u.id}</td>
                          <td className="px-5 py-3.5 font-medium text-white">
                            {u.username}{" "}
                            {isSelf && (
                              <span className="ml-1 text-[10px] px-1.5 py-0.5 rounded bg-indigo-500/20 text-indigo-300">
                                YOU
                              </span>
                            )}
                          </td>
                          <td className="px-5 py-3.5 text-slate-300">{u.email}</td>
                          <td className="px-5 py-3.5">
                            <select
                              disabled={isSelf}
                              value={u.role}
                              onChange={(e) => void handleRoleChange(u, e.target.value as Role)}
                              className="rounded-md border border-slate-700 bg-slate-950 px-2.5 py-1 text-xs text-white disabled:opacity-50"
                            >
                              <option value="ROLE_USER">ROLE_USER</option>
                              <option value="ROLE_MANAGER">ROLE_MANAGER</option>
                              <option value="ROLE_ADMIN">ROLE_ADMIN</option>
                            </select>
                          </td>
                          <td className="px-5 py-3.5">
                            <span
                              className={`text-xs font-semibold px-2.5 py-0.5 rounded-full border ${
                                u.enabled
                                  ? "bg-emerald-500/20 text-emerald-300 border-emerald-500/30"
                                  : "bg-red-500/20 text-red-300 border-red-500/30"
                              }`}
                            >
                              {u.enabled ? "Active" : "Disabled"}
                            </span>
                          </td>
                          <td className="px-5 py-3.5 text-right">
                            <button
                              disabled={isSelf}
                              onClick={() => void handleToggleStatus(u)}
                              className={`px-3 py-1 rounded-md text-xs font-semibold transition disabled:opacity-40 cursor-pointer ${
                                u.enabled
                                  ? "bg-red-600/20 text-red-300 hover:bg-red-600/30"
                                  : "bg-emerald-600/20 text-emerald-300 hover:bg-emerald-600/30"
                              }`}
                            >
                              {u.enabled ? "Disable" : "Enable"}
                            </button>
                          </td>
                        </tr>
                      );
                    })
                  )}
                </tbody>
              </table>
            </div>

            {data && data.totalPages > 1 && (
              <div className="px-5 py-3 border-t border-slate-800 flex items-center justify-between text-xs text-slate-400">
                <span>
                  Page {data.number + 1} of {data.totalPages}
                </span>
                <div className="space-x-2">
                  <button
                    disabled={data.first}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}
                    className="px-3 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 cursor-pointer"
                  >
                    Previous
                  </button>
                  <button
                    disabled={data.last}
                    onClick={() => setPage((p) => p + 1)}
                    className="px-3 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 cursor-pointer"
                  >
                    Next
                  </button>
                </div>
              </div>
            )}
          </div>

          <div className="space-y-4 pt-2">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 className="text-lg font-bold text-white">Admin Audit Log</h2>
                <p className="text-xs text-slate-400">
                  History of role changes and account enable/disable actions with actor IDs and timestamps.
                </p>
              </div>
              <select
                value={actionFilter}
                onChange={(e) => {
                  setActionFilter(e.target.value);
                  setAuditPage(0);
                }}
                className="rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-sm text-white"
              >
                <option value="">All Actions</option>
                <option value="ROLE_CHANGED">ROLE_CHANGED</option>
                <option value="STATUS_CHANGED">STATUS_CHANGED</option>
              </select>
            </div>

            <div className="rounded-xl border border-slate-800 bg-slate-900/70 overflow-hidden">
              <div className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-slate-900 text-slate-400 text-xs uppercase">
                    <tr>
                      <th className="px-5 py-3">Timestamp</th>
                      <th className="px-5 py-3">Actor</th>
                      <th className="px-5 py-3">Action</th>
                      <th className="px-5 py-3">Target User</th>
                      <th className="px-5 py-3">Change</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800">
                    {auditLoading ? (
                      <tr>
                        <td colSpan={5} className="px-5 py-8 text-center text-slate-400">
                          Loading audit logs...
                        </td>
                      </tr>
                    ) : !auditData || auditData.content.length === 0 ? (
                      <tr>
                        <td colSpan={5} className="px-5 py-8 text-center text-slate-400">
                          No admin actions recorded yet.
                        </td>
                      </tr>
                    ) : (
                      auditData.content.map((entry) => (
                        <tr key={entry.id} className="hover:bg-slate-800/40">
                          <td className="px-5 py-3 text-xs text-slate-400">
                            {new Date(entry.createdAt).toLocaleString()}
                          </td>
                          <td className="px-5 py-3 text-slate-200">
                            <span className="font-medium">{entry.actorUsername}</span>{" "}
                            <span className="text-xs text-slate-400">
                              ({entry.actorId != null ? `#${entry.actorId}` : "deleted"})
                            </span>
                          </td>
                          <td className="px-5 py-3">
                            <span
                              className={`text-xs font-semibold px-2.5 py-0.5 rounded-full border ${ACTION_STYLES[entry.action]}`}
                            >
                              {entry.action}
                            </span>
                          </td>
                          <td className="px-5 py-3 text-slate-200">
                            <span className="font-medium">{entry.targetUsername}</span>{" "}
                            <span className="text-xs text-slate-400">
                              ({entry.targetUserId != null ? `#${entry.targetUserId}` : "deleted"})
                            </span>
                          </td>
                          <td className="px-5 py-3 font-mono text-xs text-slate-300">
                            <span className="text-slate-400">{entry.previousValue}</span>
                            {" → "}
                            <span className="text-white font-semibold">{entry.newValue}</span>
                          </td>
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>

              {auditData && auditData.totalPages > 1 && (
                <div className="px-5 py-3 border-t border-slate-800 flex items-center justify-between text-xs text-slate-400">
                  <span>
                    Page {auditData.number + 1} of {auditData.totalPages}
                  </span>
                  <div className="space-x-2">
                    <button
                      disabled={auditData.first}
                      onClick={() => setAuditPage((p) => Math.max(0, p - 1))}
                      className="px-3 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 cursor-pointer"
                    >
                      Previous
                    </button>
                    <button
                      disabled={auditData.last}
                      onClick={() => setAuditPage((p) => p + 1)}
                      className="px-3 py-1 rounded bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 cursor-pointer"
                    >
                      Next
                    </button>
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </AppShell>
  );
}
