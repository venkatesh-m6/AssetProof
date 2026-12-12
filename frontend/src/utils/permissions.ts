import type { CurrentUser, Role } from '../types/api';

/** UI mirror of the SRS permission matrix (3.5). The backend enforces the same rules. */
export type Capability =
  | 'manageOrganisation'
  | 'manageUsers'
  | 'createLocations'
  | 'editLocations'
  | 'manageAssets'
  | 'manageSchedules'
  | 'createWorkOrders'
  | 'assignWork'
  | 'reviewWork'
  | 'viewAudit'
  | 'runScheduler'
  | 'connectClaude';

const matrix: Record<Capability, Role[]> = {
  manageOrganisation: ['ADMIN'],
  manageUsers: ['ADMIN'],
  createLocations: ['ADMIN'],
  editLocations: ['ADMIN', 'MANAGER'],
  manageAssets: ['ADMIN', 'MANAGER'],
  manageSchedules: ['ADMIN', 'MANAGER'],
  createWorkOrders: ['ADMIN', 'MANAGER'],
  assignWork: ['ADMIN', 'MANAGER'],
  reviewWork: ['ADMIN', 'MANAGER'],
  viewAudit: ['ADMIN'],
  runScheduler: ['ADMIN'],
  connectClaude: ['ADMIN', 'MANAGER', 'TECHNICIAN', 'VIEWER'],
};

export function can(user: Pick<CurrentUser, 'role'> | null | undefined, capability: Capability): boolean {
  return !!user && matrix[capability].includes(user.role);
}

export const ROLE_LABELS: Record<Role, string> = {
  ADMIN: 'Admin',
  MANAGER: 'Facility Manager',
  TECHNICIAN: 'Technician',
  VIEWER: 'Viewer',
};
