import { http, type Query } from './http';
import type {
  Asset,
  AssetStatus,
  AuditEntry,
  AuthResult,
  CurrentUser,
  DashboardSummary,
  GenerationResult,
  InspectionValue,
  Location,
  NoteView,
  Organisation,
  Page,
  Priority,
  Role,
  Schedule,
  TechnicianOption,
  Upcoming,
  User,
  UserStatus,
  UserWithTemporaryPassword,
  WorkOrder,
  WorkOrderDetail,
  WorkType,
  FrequencyType,
  ChecklistItemView,
} from '../types/api';

export interface RegisterInput {
  organisationName: string;
  adminName: string;
  adminEmail: string;
  password: string;
  country: string;
  timezone: string;
}

export interface LocationInput {
  name: string;
  address?: string;
  city?: string;
  region?: string;
  country: string;
  timezone?: string;
  status?: 'ACTIVE' | 'DEACTIVATED';
}

export interface AssetInput {
  locationId: string;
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
}

export interface ChecklistInput {
  description: string;
  required: boolean;
}

export interface ScheduleInput {
  assetId: string;
  name: string;
  description?: string;
  workType: WorkType;
  priority: Priority;
  frequencyType: FrequencyType;
  intervalValue: number;
  startDate: string;
  checklistItems: ChecklistInput[];
  defaultAssigneeId?: string;
}

export interface WorkOrderInput {
  assetId: string;
  workType: WorkType;
  title: string;
  description?: string;
  priority: Priority;
  dueDate: string;
  assignedTo?: string;
  checklistItems?: ChecklistInput[];
}

export interface ResultInput {
  checklistItemId: string;
  result: InspectionValue;
  notes?: string;
}

export const authApi = {
  register: (input: RegisterInput) => http.post<AuthResult>('/auth/register', input),
  login: (email: string, password: string) => http.post<AuthResult>('/auth/login', { email, password }),
  logout: () => http.post<void>('/auth/logout'),
  me: () => http.get<CurrentUser>('/auth/me'),
  changePassword: (currentPassword: string, newPassword: string) =>
    http.post<AuthResult>('/auth/change-password', { currentPassword, newPassword }),
  issueMcpToken: () => http.post<{ token: string; expiresAt: string; endpointPath: string }>('/auth/mcp-token'),
  revokeMcpTokens: () => http.post<void>('/auth/mcp-token/revoke'),
};

export const organisationApi = {
  get: () => http.get<Organisation>('/organisation'),
  update: (input: { name: string; country: string; timezone: string }) => http.put<Organisation>('/organisation', input),
};

export const locationApi = {
  list: () => http.get<Location[]>('/locations'),
  get: (id: string) => http.get<Location>(`/locations/${id}`),
  create: (input: LocationInput) => http.post<Location>('/locations', input),
  update: (id: string, input: LocationInput) => http.put<Location>(`/locations/${id}`, input),
};

export const userApi = {
  list: (q: { role?: Role; status?: UserStatus; search?: string; page?: number; size?: number }) =>
    http.get<Page<User>>('/users', q as Query),
  create: (input: { fullName: string; email: string; role: Role; temporaryPassword?: string; locationIds: string[] }) =>
    http.post<UserWithTemporaryPassword>('/users', input),
  update: (id: string, input: { fullName: string; role: Role }) => http.put<User>(`/users/${id}`, input),
  setStatus: (id: string, status: UserStatus) => http.patch<User>(`/users/${id}/status`, { status }),
  setLocations: (id: string, locationIds: string[]) => http.put<User>(`/users/${id}/locations`, { locationIds }),
  resetPassword: (id: string) => http.post<UserWithTemporaryPassword>(`/users/${id}/reset-password`, {}),
  technicians: (locationId: string) => http.get<TechnicianOption[]>('/users/technicians', { locationId }),
};

export const assetApi = {
  list: (q: { locationId?: string; category?: string; status?: AssetStatus; search?: string; page?: number; size?: number }) =>
    http.get<Page<Asset>>('/assets', q as Query),
  categories: () => http.get<string[]>('/assets/categories'),
  get: (id: string) => http.get<Asset>(`/assets/${id}`),
  create: (input: AssetInput) => http.post<Asset>('/assets', input),
  update: (id: string, input: AssetInput) => http.put<Asset>(`/assets/${id}`, input),
  setStatus: (id: string, status: AssetStatus, reason?: string) =>
    http.patch<Asset>(`/assets/${id}/status`, { status, reason }),
  history: (id: string, page = 0, size = 25) => http.get<Page<AuditEntry>>(`/assets/${id}/history`, { page, size }),
};

export const scheduleApi = {
  list: (q: { assetId?: string; locationId?: string; status?: string; page?: number; size?: number }) =>
    http.get<Page<Schedule>>('/schedules', q as Query),
  get: (id: string) => http.get<Schedule>(`/schedules/${id}`),
  create: (input: ScheduleInput) => http.post<Schedule>('/schedules', input),
  update: (id: string, input: ScheduleInput) => http.put<Schedule>(`/schedules/${id}`, input),
  pause: (id: string) => http.post<Schedule>(`/schedules/${id}/pause`),
  resume: (id: string) => http.post<Schedule>(`/schedules/${id}/resume`),
  runGeneration: () => http.post<GenerationResult>('/schedules/run-generation'),
};

export interface WorkOrderQuery {
  status?: string[];
  locationId?: string;
  assetId?: string;
  assignedTo?: string;
  workType?: WorkType;
  priority?: Priority;
  source?: string;
  overdue?: boolean;
  dueFrom?: string;
  dueTo?: string;
  search?: string;
  sort?: string;
  page?: number;
  size?: number;
}

export const workOrderApi = {
  list: (q: WorkOrderQuery) => http.get<Page<WorkOrder>>('/work-orders', q as Query),
  get: (id: string) => http.get<WorkOrderDetail>(`/work-orders/${id}`),
  create: (input: WorkOrderInput) => http.post<WorkOrder>('/work-orders', input),
  update: (id: string, input: { title: string; description?: string; priority: Priority; dueDate: string }) =>
    http.put<WorkOrder>(`/work-orders/${id}`, input),
  assign: (id: string, technicianId: string) => http.post<WorkOrder>(`/work-orders/${id}/assign`, { technicianId }),
  start: (id: string) => http.post<WorkOrder>(`/work-orders/${id}/start`),
  hold: (id: string, reason: string) => http.post<WorkOrder>(`/work-orders/${id}/hold`, { reason }),
  addNote: (id: string, note: string) => http.post<NoteView>(`/work-orders/${id}/notes`, { note }),
  addChecklistItems: (id: string, items: ChecklistInput[]) =>
    http.post<WorkOrderDetail>(`/work-orders/${id}/checklist-items`, { items }),
  saveResults: (id: string, results: ResultInput[]) =>
    http.put<ChecklistItemView[]>(`/work-orders/${id}/inspection-results`, { results }),
  submit: (id: string, completionNotes: string, checklistResults?: ResultInput[]) =>
    http.post<WorkOrder>(`/work-orders/${id}/submit`, { completionNotes, checklistResults }),
  review: (id: string, decision: 'APPROVE' | 'RETURN', comments?: string) =>
    http.post<WorkOrder>(`/work-orders/${id}/review`, { decision, comments }),
  reopen: (id: string, reason: string) => http.post<WorkOrder>(`/work-orders/${id}/reopen`, { reason }),
  cancel: (id: string, reason: string) => http.post<WorkOrder>(`/work-orders/${id}/cancel`, { reason }),
  createRepair: (id: string, input: { title?: string; description?: string; priority?: Priority; dueDate?: string; assignedTo?: string }) =>
    http.post<WorkOrder>(`/work-orders/${id}/repair-work-order`, input),
};

export const dashboardApi = {
  summary: (locationId?: string) => http.get<DashboardSummary>('/dashboard/summary', { locationId }),
  overdue: (locationId?: string) => http.get<Page<WorkOrder>>('/dashboard/overdue', { locationId, size: 10 }),
  upcoming: (locationId?: string) => http.get<Upcoming>('/dashboard/upcoming', { locationId }),
  pendingReview: (locationId?: string) => http.get<Page<WorkOrder>>('/dashboard/pending-review', { locationId, size: 10 }),
};

export const auditApi = {
  list: (q: { entityType?: string; entityId?: string; action?: string; channel?: string; page?: number; size?: number }) =>
    http.get<Page<AuditEntry>>('/audit-logs', q as Query),
};
