import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { scheduleApi } from '../services/api';
import { useCurrentUser } from '../features/auth/AuthContext';
import { useLocations } from '../hooks/useData';
import { ScheduleFormModal } from '../features/schedules/ScheduleForm';
import { ScheduleTable } from '../features/schedules/ScheduleTable';
import { Button, Card, EmptyState, ErrorState, Loading, PageHeader, Pagination } from '../components/ui';
import { useToast } from '../components/Toast';
import { can } from '../utils/permissions';

/** Schedule management (SRS 12.2). */
export function SchedulesPage() {
  const user = useCurrentUser();
  const notify = useToast();
  const queryClient = useQueryClient();
  const [params, setParams] = useSearchParams();
  const [adding, setAdding] = useState(false);
  const locations = useLocations();
  const locationId = params.get('locationId') ?? '';
  const status = params.get('status') ?? '';
  const page = Number(params.get('page') ?? 0);
  const update = (key: string, value: string) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    if (key !== 'page') next.delete('page');
    setParams(next, { replace: true });
  };
  const query = useQuery({
    queryKey: ['schedules', { locationId, status, page }],
    queryFn: () => scheduleApi.list({ locationId: locationId || undefined, status: status || undefined, page, size: 20 }),
    placeholderData: keepPreviousData,
  });
  const run = useMutation({
    mutationFn: scheduleApi.runGeneration,
    onSuccess: (r) => {
      void queryClient.invalidateQueries();
      notify(
        r.workOrdersCreated > 0
          ? `${r.workOrdersCreated} work order${r.workOrdersCreated === 1 ? '' : 's'} generated`
          : 'No work was due. Nothing generated.',
        r.failures ? 'error' : 'success',
      );
    },
    onError: (e) => notify(e instanceof Error ? e.message : 'Generation failed', 'error'),
  });
  const canManage = can(user, 'manageSchedules');

  return (
    <>
      <PageHeader
        title="Maintenance schedules"
        subtitle="Recurring rules that generate work orders when an occurrence becomes due"
        actions={
          <>
            {can(user, 'runScheduler') && (
              <Button onClick={() => run.mutate()} loading={run.isPending} title="The scheduler also runs automatically every 15 minutes">
                Generate due work now
              </Button>
            )}
            {canManage && (
              <Button variant="primary" onClick={() => setAdding(true)}>
                + New schedule
              </Button>
            )}
          </>
        }
      />
      <Card>
        <div className="filters">
          <select aria-label="Location" value={locationId} onChange={(e) => update('locationId', e.target.value)}>
            <option value="">All locations</option>
            {locations.data?.map((l) => (
              <option key={l.id} value={l.id}>
                {l.name}
              </option>
            ))}
          </select>
          <select aria-label="Status" value={status} onChange={(e) => update('status', e.target.value)}>
            <option value="">Active and paused</option>
            <option value="ACTIVE">Active</option>
            <option value="PAUSED">Paused</option>
          </select>
        </div>
        {query.isLoading ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} onRetry={() => void query.refetch()} />
        ) : query.data && query.data.items.length > 0 ? (
          <>
            <ScheduleTable items={query.data.items} />
            <Pagination page={query.data.page} totalPages={query.data.totalPages} totalItems={query.data.totalItems} onChange={(p) => update('page', String(p))} />
          </>
        ) : (
          <EmptyState
            title="No schedules"
            message={canManage ? 'Create a schedule to plan recurring maintenance or inspections.' : 'No schedules have been set up for your locations.'}
            action={canManage ? <Button variant="primary" onClick={() => setAdding(true)}>Create a schedule</Button> : undefined}
          />
        )}
      </Card>
      {adding && <ScheduleFormModal open onClose={() => setAdding(false)} />}
    </>
  );
}
