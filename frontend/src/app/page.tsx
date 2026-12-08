"use client";

import React, { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import {
  AlertTriangle,
  BarChart3,
  Box,
  DollarSign,
  FolderTree,
  Layers,
  PieChart,
  ShoppingCart,
  TrendingUp,
} from "lucide-react";
import { AppShell } from "@/components/AppShell";
import { ProductThumbnail } from "@/components/ProductThumbnail";
import { useAuth } from "@/context/AuthContext";
import { apiFetch } from "@/lib/api";
import type {
  AnalyticsSummary,
  Category,
  DailyRevenuePoint,
  Order,
  OrderStatus,
  PageResponse,
  Product,
} from "@/types/api";

const RANGE_OPTIONS = [7, 14, 30] as const;

const STATUS_META: Record<OrderStatus, { label: string; color: string; stroke: string; badge: string }> = {
  PENDING: {
    label: "Pending",
    color: "bg-amber-400",
    stroke: "#fbbf24",
    badge: "bg-amber-500/20 text-amber-300 border-amber-500/30",
  },
  CONFIRMED: {
    label: "Confirmed",
    color: "bg-sky-400",
    stroke: "#38bdf8",
    badge: "bg-sky-500/20 text-sky-300 border-sky-500/30",
  },
  SHIPPED: {
    label: "Shipped",
    color: "bg-indigo-400",
    stroke: "#818cf8",
    badge: "bg-indigo-500/20 text-indigo-300 border-indigo-500/30",
  },
  DELIVERED: {
    label: "Delivered",
    color: "bg-emerald-400",
    stroke: "#34d399",
    badge: "bg-emerald-500/20 text-emerald-300 border-emerald-500/30",
  },
  CANCELLED: {
    label: "Cancelled",
    color: "bg-rose-400",
    stroke: "#fb7185",
    badge: "bg-rose-500/20 text-rose-300 border-rose-500/30",
  },
};

function formatCurrency(value: number): string {
  return `$${value.toLocaleString("en-US", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

function formatShortDate(isoDate: string): string {
  const parts = isoDate.split("-");
  if (parts.length !== 3) return isoDate;
  return `${parts[1]}/${parts[2]}`;
}

export default function DashboardPage() {
  const { user, isManagerOrAdmin } = useAuth();
  const [days, setDays] = useState<number>(14);
  const [scopeOverride, setScopeOverride] = useState<"store" | "my" | null>(null);
  const [summary, setSummary] = useState<AnalyticsSummary | null>(null);
  const [lowStock, setLowStock] = useState<Product[]>([]);
  const [hoveredPoint, setHoveredPoint] = useState<DailyRevenuePoint | null>(null);
  const [loading, setLoading] = useState(true);

  const effectiveScope: "store" | "my" = isManagerOrAdmin ? (scopeOverride ?? "store") : "my";
  const browserTz =
    typeof Intl !== "undefined"
      ? Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC"
      : "UTC";

  const loadDashboard = useCallback(async () => {
    if (!user) return;
    setLoading(true);
    try {
      const [analyticsRes, lowStockList] = await Promise.all([
        apiFetch<AnalyticsSummary>(
          `/api/analytics/summary?days=${days}&scope=${effectiveScope}&tz=${encodeURIComponent(browserTz)}`
        ),
        apiFetch<Product[]>("/api/products/low-stock?threshold=5"),
      ]);
      setSummary(analyticsRes);
      setLowStock(lowStockList);
    } catch {
      // Fallback to basic endpoints if analytics summary is temporarily unavailable
      try {
        const [productsPage, categoriesPage, lowStockList, ordersPage] = await Promise.all([
          apiFetch<PageResponse<Product>>("/api/products?size=1"),
          apiFetch<PageResponse<Category>>("/api/categories?size=1"),
          apiFetch<Product[]>("/api/products/low-stock?threshold=5"),
          apiFetch<PageResponse<Order>>(
            effectiveScope === "store" ? "/api/orders?size=1" : "/api/orders/my?size=1"
          ),
        ]);
        setLowStock(lowStockList);
        setSummary({
          scope: effectiveScope,
          days,
          totalProducts: productsPage.totalElements,
          totalCategories: categoriesPage.totalElements,
          totalStockUnits: 0,
          inventoryValue: 0,
          lowStockCount: lowStockList.length,
          totalOrders: ordersPage.totalElements,
          totalRevenue: 0,
          windowRevenue: 0,
          dailyRevenue: [],
          ordersByStatus: [],
          topProducts: [],
        });
      } catch {
        // handled gracefully
      }
    } finally {
      setLoading(false);
    }
  }, [user, days, effectiveScope, browserTz]);

  useEffect(() => {
    queueMicrotask(() => {
      void loadDashboard();
    });
  }, [loadDashboard]);

  const dailyPoints = summary?.dailyRevenue ?? [];
  const maxDailyRevenue = Math.max(...dailyPoints.map((p) => p.revenue), 1);
  const statusItems = summary?.ordersByStatus ?? [];
  const totalStatusOrders = statusItems.reduce((acc, s) => acc + s.count, 0);
  const topProducts = summary?.topProducts ?? [];
  const maxUnitsSold = Math.max(...topProducts.map((p) => p.unitsSold), 1);

  const donutRadius = 52;
  const donutCircumference = 2 * Math.PI * donutRadius;

  return (
    <AppShell>
      <div className="space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold text-white">Dashboard</h1>
            <p className="text-sm text-slate-400 mt-1">
              {effectiveScope === "store"
                ? "Live store-wide revenue, order status distribution, and inventory valuation."
                : "Your personal order activity, spending trend, and live catalog stock overview."}
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            {isManagerOrAdmin && (
              <div className="inline-flex rounded-lg border border-slate-800 bg-slate-900 p-1 text-xs font-medium">
                <button
                  type="button"
                  onClick={() => setScopeOverride("store")}
                  className={`px-3 py-1.5 rounded-md transition cursor-pointer ${
                    effectiveScope === "store"
                      ? "bg-indigo-600 text-white"
                      : "text-slate-400 hover:text-white"
                  }`}
                >
                  Store Analytics
                </button>
                <button
                  type="button"
                  onClick={() => setScopeOverride("my")}
                  className={`px-3 py-1.5 rounded-md transition cursor-pointer ${
                    effectiveScope === "my"
                      ? "bg-indigo-600 text-white"
                      : "text-slate-400 hover:text-white"
                  }`}
                >
                  My Analytics
                </button>
              </div>
            )}

            <div
              role="group"
              aria-label="Analytics time window"
              className="inline-flex rounded-lg border border-slate-800 bg-slate-900 p-1 text-xs font-medium"
            >
              {RANGE_OPTIONS.map((option) => (
                <button
                  key={option}
                  type="button"
                  onClick={() => {
                    setHoveredPoint(null);
                    setDays(option);
                  }}
                  className={`px-2.5 py-1.5 rounded-md transition cursor-pointer ${
                    days === option
                      ? "bg-slate-800 text-white shadow-sm"
                      : "text-slate-400 hover:text-white"
                  }`}
                >
                  {option}D
                </button>
              ))}
            </div>
          </div>
        </div>

        {/* KPI Cards */}
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6 gap-4">
          <Link
            href="/orders"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 hover:border-slate-700 transition"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium uppercase tracking-wider text-slate-400">
                {effectiveScope === "store" ? "Net Revenue" : "My Spend"}
              </span>
              <DollarSign className="h-4 w-4 text-emerald-400" />
            </div>
            <p className="mt-2.5 text-2xl font-bold text-white truncate">
              {loading ? "—" : formatCurrency(summary?.totalRevenue ?? 0)}
            </p>
            <p className="mt-1 text-[11px] text-slate-400">Excludes cancelled</p>
          </Link>

          <Link
            href="/products"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 hover:border-slate-700 transition"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Inventory Value
              </span>
              <Layers className="h-4 w-4 text-violet-400" />
            </div>
            <p className="mt-2.5 text-2xl font-bold text-white truncate">
              {loading ? "—" : formatCurrency(summary?.inventoryValue ?? 0)}
            </p>
            <p className="mt-1 text-[11px] text-slate-400">
              {loading ? "—" : `${(summary?.totalStockUnits ?? 0).toLocaleString("en-US")} total units`}
            </p>
          </Link>

          <Link
            href="/products"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 hover:border-slate-700 transition"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Total Products
              </span>
              <Box className="h-4 w-4 text-indigo-400" />
            </div>
            <p className="mt-2.5 text-2xl font-bold text-white">
              {loading ? "—" : (summary?.totalProducts ?? 0)}
            </p>
            <p className="mt-1 text-[11px] text-slate-400">Active SKUs</p>
          </Link>

          <Link
            href="/categories"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 hover:border-slate-700 transition"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Categories
              </span>
              <FolderTree className="h-4 w-4 text-teal-400" />
            </div>
            <p className="mt-2.5 text-2xl font-bold text-white">
              {loading ? "—" : (summary?.totalCategories ?? 0)}
            </p>
            <p className="mt-1 text-[11px] text-slate-400">Catalog groups</p>
          </Link>

          <Link
            href="/orders"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 hover:border-slate-700 transition"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium uppercase tracking-wider text-slate-400">
                {effectiveScope === "store" ? "All Orders" : "My Orders"}
              </span>
              <ShoppingCart className="h-4 w-4 text-sky-400" />
            </div>
            <p className="mt-2.5 text-2xl font-bold text-white">
              {loading ? "—" : (summary?.totalOrders ?? 0)}
            </p>
            <p className="mt-1 text-[11px] text-slate-400">Lifetime count</p>
          </Link>

          <Link
            href="/products"
            className="rounded-xl border border-slate-800 bg-slate-900/70 p-4 hover:border-slate-700 transition"
          >
            <div className="flex items-center justify-between">
              <span className="text-xs font-medium uppercase tracking-wider text-slate-400">
                Low Stock (&le; 5)
              </span>
              <AlertTriangle className="h-4 w-4 text-amber-400" />
            </div>
            <p className="mt-2.5 text-2xl font-bold text-white">
              {loading ? "—" : (summary?.lowStockCount ?? lowStock.length)}
            </p>
            <p className="mt-1 text-[11px] text-slate-400">Needs restock</p>
          </Link>
        </div>

        {/* Interactive Charts Row */}
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
          {/* Daily Revenue & Orders Bar Chart */}
          <div className="lg:col-span-2 rounded-xl border border-slate-800 bg-slate-900/70 p-5 flex flex-col justify-between">
            <div className="flex flex-wrap items-start justify-between gap-3 mb-4">
              <div>
                <h2 className="font-semibold text-white flex items-center gap-2">
                  <BarChart3 className="h-4 w-4 text-indigo-400" />
                  {effectiveScope === "store" ? "Revenue Trend" : "Spending Trend"} (Last {days} Days)
                </h2>
                <p className="text-xs text-slate-400 mt-0.5">
                  Hover any bar to inspect daily non-cancelled order volume and revenue ({browserTz}).
                </p>
              </div>
              <div className="text-right">
                <span className="text-[11px] uppercase tracking-wider text-slate-400 block">
                  {hoveredPoint ? hoveredPoint.date : `${days}-Day Total`}
                </span>
                <span className="text-lg font-bold text-emerald-400">
                  {loading
                    ? "—"
                    : formatCurrency(
                        hoveredPoint ? hoveredPoint.revenue : (summary?.windowRevenue ?? 0)
                      )}
                </span>
                {hoveredPoint && (
                  <span className="block text-[11px] text-slate-300">
                    {hoveredPoint.orderCount} {hoveredPoint.orderCount === 1 ? "order" : "orders"}
                  </span>
                )}
              </div>
            </div>

            {loading ? (
              <div className="h-52 flex items-center justify-center text-sm text-slate-400">
                Loading chart...
              </div>
            ) : dailyPoints.length === 0 ? (
              <div className="h-52 flex items-center justify-center text-sm text-slate-400">
                No daily trend data available.
              </div>
            ) : (
              <div className="space-y-2">
                <div
                  className="h-48 flex items-end gap-1.5 pt-4 border-b border-slate-800 px-1"
                  onMouseLeave={() => setHoveredPoint(null)}
                >
                  {dailyPoints.map((point) => {
                    const heightPct =
                      point.revenue > 0
                        ? Math.max(8, Math.round((point.revenue / maxDailyRevenue) * 100))
                        : 2;
                    const isHovered = hoveredPoint?.date === point.date;
                    return (
                      <button
                        key={point.date}
                        type="button"
                        aria-label={`${point.date}: ${formatCurrency(point.revenue)} (${point.orderCount} orders)`}
                        onMouseEnter={() => setHoveredPoint(point)}
                        onFocus={() => setHoveredPoint(point)}
                        className="group flex-1 h-full flex flex-col justify-end items-center focus:outline-none cursor-pointer"
                      >
                        <div
                          style={{ height: `${heightPct}%` }}
                          className={`w-full max-w-8 rounded-t-md transition-all ${
                            point.revenue === 0
                              ? "bg-slate-800/80 group-hover:bg-slate-700"
                              : isHovered
                                ? "bg-emerald-400 shadow-lg shadow-emerald-500/20"
                                : "bg-indigo-500/85 group-hover:bg-indigo-400"
                          }`}
                        />
                      </button>
                    );
                  })}
                </div>
                <div className="flex justify-between text-[11px] text-slate-400 font-mono px-1">
                  <span>{formatShortDate(dailyPoints[0].date)}</span>
                  <span>
                    {formatShortDate(dailyPoints[Math.floor(dailyPoints.length / 2)].date)}
                  </span>
                  <span>{formatShortDate(dailyPoints[dailyPoints.length - 1].date)}</span>
                </div>
              </div>
            )}
          </div>

          {/* Order Status Donut Breakdown */}
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5 flex flex-col justify-between">
            <div>
              <h2 className="font-semibold text-white flex items-center gap-2">
                <PieChart className="h-4 w-4 text-sky-400" />
                Order Status Breakdown
              </h2>
              <p className="text-xs text-slate-400 mt-0.5">
                Distribution across workflow stages.
              </p>
            </div>

            {loading ? (
              <div className="py-12 text-center text-sm text-slate-400">Loading breakdown...</div>
            ) : (
              <div className="mt-4 space-y-4">
                <div className="flex items-center justify-center">
                  <div className="relative h-36 w-36 flex items-center justify-center">
                    <svg viewBox="0 0 140 140" className="h-36 w-36 -rotate-90">
                      <circle
                        cx="70"
                        cy="70"
                        r={donutRadius}
                        fill="transparent"
                        stroke="#1e293b"
                        strokeWidth="16"
                      />
                      {totalStatusOrders > 0 &&
                        (() => {
                          let cumulative = 0;
                          return statusItems.map((item) => {
                            if (item.count <= 0) return null;
                            const fraction = item.count / totalStatusOrders;
                            const dash = fraction * donutCircumference;
                            const offset = -cumulative * donutCircumference;
                            cumulative += fraction;
                            return (
                              <circle
                                key={item.status}
                                cx="70"
                                cy="70"
                                r={donutRadius}
                                fill="transparent"
                                stroke={STATUS_META[item.status].stroke}
                                strokeWidth="16"
                                strokeDasharray={`${dash} ${donutCircumference}`}
                                strokeDashoffset={offset}
                              />
                            );
                          });
                        })()}
                    </svg>
                    <div className="absolute inset-0 flex flex-col items-center justify-center">
                      <span className="text-2xl font-bold text-white">{totalStatusOrders}</span>
                      <span className="text-[10px] uppercase tracking-wider text-slate-400">
                        Orders
                      </span>
                    </div>
                  </div>
                </div>

                <div className="space-y-2">
                  {statusItems.map((item) => {
                    const meta = STATUS_META[item.status];
                    const pct =
                      totalStatusOrders > 0
                        ? Math.round((item.count / totalStatusOrders) * 100)
                        : 0;
                    return (
                      <div
                        key={item.status}
                        className="flex items-center justify-between text-xs"
                      >
                        <div className="flex items-center gap-2">
                          <span className={`h-2.5 w-2.5 rounded-full ${meta.color}`} />
                          <span className="text-slate-300">{meta.label}</span>
                        </div>
                        <div className="flex items-center gap-2 font-mono">
                          <span className="text-white font-semibold">{item.count}</span>
                          <span className="text-slate-500 w-9 text-right">{pct}%</span>
                        </div>
                      </div>
                    );
                  })}
                </div>
              </div>
            )}
          </div>
        </div>

        {/* Top Products & Low-Stock Row */}
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
          {/* Top-Selling Products */}
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 overflow-hidden">
            <div className="px-5 py-4 border-b border-slate-800 flex items-center justify-between">
              <h2 className="font-semibold text-white flex items-center gap-2">
                <TrendingUp className="h-4 w-4 text-emerald-400" />
                {effectiveScope === "store" ? "Top-Selling Products" : "Most Ordered Products"}
              </h2>
              <Link href="/orders" className="text-xs text-indigo-400 hover:text-indigo-300">
                View orders &rarr;
              </Link>
            </div>

            {loading ? (
              <div className="p-6 text-sm text-slate-400">Loading top products...</div>
            ) : topProducts.length === 0 ? (
              <div className="p-6 text-sm text-slate-400">
                No completed or active order items yet. Place an order to populate product rankings.
              </div>
            ) : (
              <div className="p-5 space-y-4">
                {topProducts.map((item, idx) => {
                  const widthPct = Math.max(
                    6,
                    Math.round((item.unitsSold / maxUnitsSold) * 100)
                  );
                  return (
                    <div key={item.productId} className="space-y-1.5">
                      <div className="flex items-center justify-between text-sm gap-2">
                        <div className="min-w-0 flex items-center gap-2">
                          <span className="text-xs font-bold text-indigo-400 w-5">
                            #{idx + 1}
                          </span>
                          <span className="font-medium text-white truncate">
                            {item.productName}
                          </span>
                          <span className="font-mono text-xs text-slate-400">
                            {item.productSku}
                          </span>
                        </div>
                        <div className="shrink-0 flex items-center gap-3 text-xs">
                          <span className="px-2 py-0.5 rounded-full bg-indigo-500/20 text-indigo-300 border border-indigo-500/30 font-semibold">
                            {item.unitsSold} {item.unitsSold === 1 ? "unit" : "units"}
                          </span>
                          <span className="font-mono font-semibold text-emerald-300">
                            {formatCurrency(item.revenue)}
                          </span>
                        </div>
                      </div>
                      <div className="h-2 w-full rounded-full bg-slate-800 overflow-hidden">
                        <div
                          style={{ width: `${widthPct}%` }}
                          className="h-full rounded-full bg-gradient-to-r from-indigo-500 to-emerald-400"
                        />
                      </div>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {/* Low-Stock Alerts */}
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 overflow-hidden">
            <div className="px-5 py-4 border-b border-slate-800 flex items-center justify-between">
              <h2 className="font-semibold text-white flex items-center gap-2">
                <AlertTriangle className="h-4 w-4 text-amber-400" />
                Low-Stock Alerts (threshold &le; 5)
              </h2>
              <Link href="/products" className="text-xs text-indigo-400 hover:text-indigo-300">
                View all products &rarr;
              </Link>
            </div>
            {loading ? (
              <div className="p-6 text-sm text-slate-400">Loading...</div>
            ) : lowStock.length === 0 ? (
              <div className="p-6 text-sm text-slate-400">
                All products have healthy stock levels.
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-sm text-left">
                  <thead className="bg-slate-900 text-slate-400 text-xs uppercase">
                    <tr>
                      <th className="px-5 py-3">Product</th>
                      <th className="px-5 py-3">SKU</th>
                      <th className="px-5 py-3">Category</th>
                      <th className="px-5 py-3 text-right">Stock</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-800">
                    {lowStock.map((p) => (
                      <tr key={p.id} className="hover:bg-slate-800/40">
                        <td className="px-5 py-3 font-medium text-white">
                          <div className="flex items-center gap-2.5">
                            <ProductThumbnail src={p.imageUrl} alt={p.name} size="sm" />
                            <span>{p.name}</span>
                          </div>
                        </td>
                        <td className="px-5 py-3 font-mono text-xs text-slate-300">{p.sku}</td>
                        <td className="px-5 py-3 text-slate-300">{p.category?.name ?? "—"}</td>
                        <td className="px-5 py-3 text-right">
                          <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-500/20 text-amber-300 border border-amber-500/30">
                            {p.stockQuantity}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      </div>
    </AppShell>
  );
}
