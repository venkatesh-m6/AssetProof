import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import { dashboardApi } from '../services/api';
import { useCurrentUser } from '../features/auth/AuthContext';
import { useLocations } from '../hooks/useData';
import { Card, EmptyState, ErrorState, Loading, PageHeader } from '../components/ui';
import { WorkOrderTable } from '../components/WorkOrderTable';
import { can } from '../utils/permissions';
import { formatDate, WORK_TYPE_LABELS } from '../utils/format';

function Stat({ label, value, tone, to, hint }: { label: string; value: number | undefined; tone?: string; to?: string; hint?: string }) {
  const body = (
    <>
      <span className="stat-value">{value ?? '—'}</span>
      <span className="stat-label">{label}</span>
      {hint && <span className="stat-hint">{hint}</span>}
    </>
  );
  return to ? (
    <Link to={to} className={`stat stat-link${tone ? ' stat-' + tone : ''}`}>
      {body}
    </Link>
  ) : (
    <div className={`stat${tone ? ' stat-' + tone : ''}`}>{body}</div>
  );
}

/** Operational dashboard (FR-016, SRS 12.2). */
export function DashboardPage() {
  const user = useCurrentUser();
  const [locationId, setLocationId] = useState('');
  const locations = useLocations();
  const loc = locationId || undefined;
  const summary = useQuery({ queryKey: ['dashboard', 'summary', loc], queryFn: () => dashboardApi.summary(loc) });
  const overdue = useQuery({ queryKey: ['dashboard', 'overdue', loc], queryFn: () => dashboardApi.overdue(loc) });
  const pending = useQuery({
    queryKey: ['dashboard', 'pending', loc],
    queryFn: () => dashboardApi.pendingReview(loc),
    enabled: user.role !== 'TECHNICIAN',
  });
  const upcoming = useQuery({ queryKey: ['dashboard', 'upcoming', loc], queryFn: () => dashboardApi.upcoming(loc) });
  const isTech = user.role === 'TECHNICIAN';
  const workLink = isTech ? '/my-work' : '/work-orders';
  const q = (params: string) => `${workLink}?${params}${loc ? `&locationId=${loc}` : ''}`;
  const s = summary.data;

  return (
    <>
      <PageHeader
        title={`Good ${greeting()}, ${user.fullName.split(' ')[0]}`}
        subtitle={s ? `Today is ${formatDate(s.today)} · ${user.organisationName}` : user.organisationName}
        actions={
          (locations.data?.length ?? 0) > 1 && (
            <label className="inline-filter">
              <span>Location</span>
              <select value={locationId} onChange={(e) => setLocationId(e.target.value)} aria-label="Filter by location">
                <option value="">All permitted locations</option>
                {locations.data?.map((l) => (
                  <option key={l.id} value={l.id}>
                    {l.name}
                  </option>
                ))}
              </select>
            </label>
          )
        }
      />

      {summary.isLoading && <Loading />}
      {summary.error && <ErrorState error={summary.error} onRetry={() => void summary.refetch()} />}
      {s && (
        <div className="stats-grid">
          {!isTech && <Stat label="Active assets" value={s.totalActiveAssets} to="/assets?status=ACTIVE" />}
          {!isTech && (
            <Stat label="Assets requiring attention" value={s.assetsRequiringAttention} tone={s.assetsRequiringAttention ? 'warning' : undefined} hint="Overdue work, open repairs or failed inspections" />
          )}
          <Stat label="Overdue" value={s.overdueWorkOrders} tone={s.overdueWorkOrders ? 'danger' : undefined} to={q('overdue=true')} />
          <Stat label="Due today" value={s.dueToday} to={q(`status=OPEN&status=ASSIGNED&status=IN_PROGRESS&status=ON_HOLD&dueFrom=${s.today}&dueTo=${s.today}`)} />
          <Stat label="Open" value={s.openWorkOrders} to={q('status=OPEN')} />
          <Stat label="Assigned" value={s.assignedWorkOrders} to={q('status=ASSIGNED')} />
          <Stat label="In progress" value={s.inProgressWorkOrders} to={q('status=IN_PROGRESS')} />
          {s.onHoldWorkOrders > 0 && <Stat label="On hold" value={s.onHoldWorkOrders} to={q('status=ON_HOLD')} />}
          <Stat label={isTech ? 'Submitted for review' : 'Awaiting your review'} value={s.submittedAwaitingReview} tone={s.submittedAwaitingReview && !isTech ? 'review' : undefined} to={q('status=SUBMITTED')} />
          <Stat label={`Upcoming maintenance (${s.upcomingWindowDays} days)`} value={s.upcomingMaintenance} />
          <Stat label={`Upcoming inspections (${s.upcomingWindowDays} days)`} value={s.upcomingInspections} />
          <Stat label="Completed in last 30 days" value={s.completedLast30Days} tone="success" />
          {s.failedInspectionsLast30Days > 0 && <Stat label="Failed inspections (30 days)" value={s.failedInspectionsLast30Days} tone="warning" />}
        </div>
      )}

      <div className="dashboard-grid">
        <Card title="Overdue work" actions={<Link to={q('overdue=true')}>View all</Link>}>
          {overdue.isLoading ? (
            <Loading />
          ) : overdue.error ? (
            <ErrorState error={overdue.error} onRetry={() => void overdue.refetch()} />
          ) : overdue.data && overdue.data.items.length > 0 ? (
            <WorkOrderTable items={overdue.data.items} compact />
          ) : (
            <EmptyState title="Nothing overdue" message="All outstanding work is within its due date." />
          )}
        </Card>

        {!isTech && (
          <Card title="Pending approvals" actions={<Link to={q('status=SUBMITTED')}>View all</Link>}>
            {pending.isLoading ? (
              <Loading />
            ) : pending.error ? (
              <ErrorState error={pending.error} onRetry={() => void pending.refetch()} />
            ) : pending.data && pending.data.items.length > 0 ? (
              <WorkOrderTable items={pending.data.items} compact />
            ) : (
              <EmptyState title="No submissions waiting" message="Technician submissions will appear here for review." />
            )}
          </Card>
        )}

        <Card title={`Upcoming maintenance and inspections`} className="span-2">
          {upcoming.isLoading ? (
            <Loading />
          ) : upcoming.error ? (
            <ErrorState error={upcoming.error} onRetry={() => void upcoming.refetch()} />
          ) : upcoming.data && (upcoming.data.workOrders.length > 0 || upcoming.data.scheduledOccurrences.length > 0) ? (
            <>
              {upcoming.data.workOrders.length > 0 && <WorkOrderTable items={upcoming.data.workOrders} />}
              {upcoming.data.scheduledOccurrences.length > 0 && (
                <>
                  <h3 className="subheading">Scheduled to be generated</h3>
                  <div className="table-wrap">
                    <table className="table">
                      <thead>
                        <tr>
                          <th scope="col">Due</th>
                          <th scope="col">Schedule</th>
                          <th scope="col">Type</th>
                          <th scope="col">Asset</th>
                          <th scope="col">Location</th>
                        </tr>
                      </thead>
                      <tbody>
                        {upcoming.data.scheduledOccurrences.map((o) => (
                          <tr key={o.scheduleId}>
                            <td className="nowrap">{formatDate(o.nextDueDate)}</td>
                            <td>{o.scheduleName}</td>
                            <td>{WORK_TYPE_LABELS[o.workType]}</td>
                            <td>
                              <Link to={`/assets/${o.assetId}`} className="primary-link">
                                {o.assetCode}
                              </Link>{' '}
                              <span className="cell-sub-inline">{o.assetName}</span>
                            </td>
                            <td>{o.locationName}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </>
              )}
            </>
          ) : (
            <EmptyState
              title="Nothing due in the next two weeks"
              message={can(user, 'manageSchedules') ? 'Create maintenance schedules to plan recurring work.' : undefined}
              action={can(user, 'manageSchedules') ? <Link to="/schedules" className="btn btn-secondary">Go to schedules</Link> : undefined}
            />
          )}
        </Card>
      </div>
    </>
  );
}

function greeting(): string {
  const h = new Date().getHours();
  return h < 12 ? 'morning' : h < 17 ? 'afternoon' : 'evening';
}
