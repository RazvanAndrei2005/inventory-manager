export type Role = "ROLE_ADMIN" | "ROLE_MANAGER" | "ROLE_USER";

export type AdminActionType = "ROLE_CHANGED" | "STATUS_CHANGED";

export type StockMovementType = "INITIAL_STOCK" | "RESTOCK" | "ADJUSTMENT" | "SALE";

export type OrderStatus = "PENDING" | "CONFIRMED" | "SHIPPED" | "DELIVERED" | "CANCELLED";

export interface PageResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface ApiErrorResponse {
  timestamp?: string;
  status: number;
  error?: string;
  message: string;
  path?: string;
}

export interface JwtResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  username: string;
  role: Role;
}

export interface UserResponse {
  id: number;
  username: string;
  email: string;
  role: Role;
  enabled: boolean;
}

export interface AdminAuditLog {
  id: number;
  action: AdminActionType;
  actorId: number | null;
  actorUsername: string;
  targetUserId: number | null;
  targetUsername: string;
  previousValue: string;
  newValue: string;
  createdAt: string;
}

export interface Category {
  id: number;
  name: string;
  description: string | null;
}

export interface Product {
  id: number;
  name: string;
  sku: string;
  price: number;
  stockQuantity: number;
  category: Category | null;
  imageUrl?: string | null;
}

export interface StockMovement {
  id: number;
  productId: number;
  productName: string;
  productSku: string;
  type: StockMovementType;
  quantityChange: number;
  quantityAfter: number;
  reason: string | null;
  createdById: number;
  createdByUsername: string;
  createdAt: string;
}

export interface OrderItem {
  id: number;
  productId: number;
  productName: string;
  productSku: string;
  quantity: number;
  unitPrice: number;
  lineTotal: number;
  productImageUrl?: string | null;
}

export interface Order {
  id: number;
  userId: number;
  username: string;
  status: OrderStatus;
  totalAmount: number;
  items: OrderItem[];
  createdAt: string;
  updatedAt: string;
}

export interface DailyRevenuePoint {
  date: string;
  revenue: number;
  orderCount: number;
}

export interface OrderStatusCount {
  status: OrderStatus;
  count: number;
}

export interface TopProduct {
  productId: number;
  productName: string;
  productSku: string;
  unitsSold: number;
  revenue: number;
}

export interface AnalyticsSummary {
  scope: "store" | "my";
  days: number;
  totalProducts: number;
  totalCategories: number;
  totalStockUnits: number;
  inventoryValue: number;
  lowStockCount: number;
  totalOrders: number;
  totalRevenue: number;
  windowRevenue: number;
  dailyRevenue: DailyRevenuePoint[];
  ordersByStatus: OrderStatusCount[];
  topProducts: TopProduct[];
}

export type AlertDeliveryStatus = "LOGGED" | "SENT" | "FAILED";
export type EmailDeliveryStatus = "SENT" | "SKIPPED" | "FAILED";
export type EmailRecipientScope = "ALL_USERS" | "STAFF";

export interface LowStockAlert {
  id: number;
  productId: number | null;
  productName: string;
  productSku: string;
  previousQuantity: number;
  currentQuantity: number;
  threshold: number;
  triggerType: string;
  reason: string | null;
  deliveryStatus: AlertDeliveryStatus;
  httpStatus: number | null;
  errorMessage: string | null;
  emailStatus?: EmailDeliveryStatus;
  emailRecipientCount?: number;
  emailErrorMessage?: string | null;
  createdAt: string;
}

export interface LowStockAlertSettings {
  enabled: boolean;
  threshold: number;
  maskedWebhookUrl?: string | null;
  webhookConfigured: boolean;
  emailEnabled?: boolean;
  emailScope?: EmailRecipientScope;
  emailProviderConfigured?: boolean;
  emailProvider?: string;
  activeRecipientCount?: number;
  updatedAt: string;
}
