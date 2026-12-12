// Shared types mirroring the backend REST contracts (docs/API_DOCUMENTATION.md).

export type Role = 'ADMIN' | 'MANAGER' | 'TECHNICIAN' | 'VIEWER';
export type UserStatus = 'ACTIVE' | 'INVITED' | 'DEACTIVATED';
export type AssetStatus = 'ACTIVE' | 'DEACTIVATED' | 'RETIRED';
export type LocationStatus = 'ACTIVE' | 'DEACTIVATED';
export type FrequencyType = 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'CUSTOM_DAYS';
export type ScheduleStatus = 'ACTIVE' | 'PAUSED';
export type WorkType = 'PREVENTIVE_MAINTENANCE' | 'INSPECTION' | 'REPAIR' | 'CORRECTIVE_MAINTENANCE';
export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
export type WorkOrderStatus =
  | 'OPEN'
  | 'ASSIGNED'
  | 'IN_PROGRESS'
  | 'ON_HOLD'
  | 'SUBMITTED'
  | 'COMPLETED'
  | 'CANCELLED';
export type InspectionValue = 'PASS' | 'FAIL' | 'NOT_APPLICABLE';
export type InspectionOutcome = 'PASSED' | 'FAILED';
export type AuditChannel = 'WEB' | 'MCP' | 'SYSTEM';

export interface ApiErrorBody {
  code: string;
  message: string;
  details?: { field: string; message: string }[];
}

export interface ApiEnvelope<T> {
  success: boolean;
  message?: string;
  data: T;
  error?: ApiErrorBody;
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface CurrentUser {
  id: string;
  organisationId: string;
  organisationName: string;
  organisationTimezone: string;
  fullName: string;
  email: string;
  role: Role;
  mustChangePassword: boolean;
  locationIds: string[];
}

export interface AuthResult {
  token: string;
  expiresAt: string;
  user: CurrentUser;
}

export interface Organisation {
  id: string;
  name: string;
  country: string;
  timezone: string;
  status: string;
  createdAt: string;
}

export interface Location {
  id: string;
  name: string;
  address?: string;
  city?: string;
  region?: string;
  country: string;
  timezone?: string;
  status: LocationStatus;
  createdAt: string;
  updatedAt: string;
}

export interface User {
  id: string;
  fullName: string;
  email: string;
  role: Role;
  status: UserStatus;
  mustChangePassword: boolean;
  locationIds: string[];
  lastLoginAt?: string;
  createdAt: string;
}

export interface UserWithTemporaryPassword {
  user: User;
  temporaryPassword: string;
}

export interface TechnicianOption {
  id: string;
  fullName: string;
  email: string;
}

export interface Asset {
  id: string;
  locationId: string;
  locationName?: string;
  assetCode: string;
  name: string;
  category: string;
  manufacturer?: string;
  model?: string;
  serialNumber?: string;
  installationDate?: string;
  purchaseDate?: string;
  warrantyEndDate?: string;
  supplier?: string;
  description?: string;
  status: AssetStatus;
  createdAt: string;
  updatedAt: string;
}

export interface ChecklistTemplateItem {
  description: string;
  required: boolean;
}

export interface Schedule {
  id: string;
  assetId: string;
  assetCode: string;
  assetName: string;
  locationId: string;
  locationName?: string;
  name: string;
  description?: string;
  workType: WorkType;
  priority: Priority;
  frequencyType: FrequencyType;
  intervalValue: number;
  startDate: string;
  nextDueDate: string;
  timezone: string;
  checklistItems: ChecklistTemplateItem[];
  defaultAssigneeId?: string;
  defaultAssigneeName?: string;
  status: ScheduleStatus;
  pauseReason?: string;
  createdAt: string;
  updatedAt: string;
}

export interface WorkOrder {
  id: string;
  workOrderNumber: number;
  title: string;
  description?: string;
  workType: WorkType;
  priority: Priority;
  status: WorkOrderStatus;
  overdue: boolean;
  dueDate: string;
  source: 'MANUAL' | 'SCHEDULED';
  assetId: string;
  assetCode?: string;
  assetName?: string;
  locationId: string;
  locationName?: string;
  scheduleId?: string;
  scheduledOccurrenceDate?: string;
  originWorkOrderId?: string;
  assignedTo?: string;
  assignedToName?: string;
  inspectionOutcome?: InspectionOutcome;
  completionNotes?: string;
  createdBy?: string;
  createdByName?: string;
  submittedBy?: string;
  submittedByName?: string;
  submittedAt?: string;
  completedAt?: string;
  cancelledAt?: string;
  reopenCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface ChecklistItemView {
  id: string;
  description: string;
  required: boolean;
  sortOrder: number;
  result?: InspectionValue;
  notes?: string;
  recordedBy?: string;
  recordedByName?: string;
  recordedAt?: string;
}

export interface NoteView {
  id: string;
  authorId: string;
  authorName?: string;
  note: string;
  createdAt: string;
}

export interface SubmissionView {
  id: string;
  submittedBy: string;
  submittedByName?: string;
  completionNotes: string;
  inspectionOutcome?: InspectionOutcome;
  submittedAt: string;
}

export interface ReviewView {
  id: string;
  reviewerId: string;
  reviewerName?: string;
  decision: 'APPROVED' | 'RETURNED' | 'REOPENED';
  comments?: string;
  reviewedAt: string;
}

export interface AuditEntry {
  id: string;
  action: string;
  entityType: string;
  entityId: string;
  assetId?: string;
  actorUserId?: string;
  actorName: string;
  channel: AuditChannel;
  changeSummary: Record<string, unknown>;
  createdAt: string;
}

export type WorkOrderAction =
  | 'EDIT'
  | 'ASSIGN'
  | 'START'
  | 'HOLD'
  | 'ADD_NOTE'
  | 'RECORD_RESULTS'
  | 'SUBMIT'
  | 'REVIEW'
  | 'REOPEN'
  | 'CANCEL'
  | 'CREATE_REPAIR';

export interface WorkOrderDetail {
  workOrder: WorkOrder;
  checklist: ChecklistItemView[];
  notes: NoteView[];
  submissions: SubmissionView[];
  reviews: ReviewView[];
  repairWorkOrders: WorkOrder[];
  timeline: AuditEntry[];
  allowedActions: WorkOrderAction[];
}

export interface DashboardSummary {
  today: string;
  upcomingWindowDays: number;
  totalActiveAssets: number;
  assetsRequiringAttention: number;
  openWorkOrders: number;
  assignedWorkOrders: number;
  inProgressWorkOrders: number;
  onHoldWorkOrders: number;
  submittedAwaitingReview: number;
  overdueWorkOrders: number;
  dueToday: number;
  upcomingMaintenance: number;
  upcomingInspections: number;
  completedLast30Days: number;
  failedInspectionsLast30Days: number;
}

export interface UpcomingOccurrence {
  scheduleId: string;
  scheduleName: string;
  workType: WorkType;
  nextDueDate: string;
  assetId: string;
  assetCode: string;
  assetName: string;
  locationId: string;
  locationName: string;
}

export interface Upcoming {
  from: string;
  to: string;
  workOrders: WorkOrder[];
  scheduledOccurrences: UpcomingOccurrence[];
}

export interface GenerationResult {
  schedulesChecked: number;
  workOrdersCreated: number;
  skippedOutstanding: number;
  skippedOther: number;
  failures: number;
}
