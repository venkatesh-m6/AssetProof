import { useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { workOrderApi } from '../services/api';
import { useCurrentUser } from '../features/auth/AuthContext';
import { useDebounced, useLocations } from '../hooks/useData';
import { WorkOrderFormModal } from '../features/workorders/WorkOrderForm';
import { WorkOrderTable } from '../components/WorkOrderTable';
import { Button, Card, EmptyState, ErrorState, Loading, PageHeader, Pagination } from '../components/ui';
import { can } from '../utils/permissions';
import { STATUS_LABELS, WORK_ORDER_STATUSES, WORK_TYPE_LABELS, WORK_TYPES } from '../utils/format';
import type { WorkType } from '../types/api';

const QUICK_FILTERS = [
  { key: 'active', label: 'Outstanding', statuses: ['OPEN', 'ASSIGNED', 'IN_PROGRESS', 'ON_HOLD'] },
  { key: 'overdue', label: 'Overdue', overdue: true },
  { key: 'review', label: 'Pending review', statuses: ['SUBMITTED'] },
  { key: 'done', label: 'Completed', statuses: ['COMPLETED'] },
  { key: 'all', label: 'All' },
] as const;

/** Work-order list with filters for overdue and pending review (SRS 12.2). Also serves technicians' "My work". */
export function WorkOrdersPage({ mine = false }: { mine?: boolean }) {
  const user = useCurrentUser();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [search, setSearch] = useState(params.get('search') ?? '');
  const debounced = useDebounced(search);
  const [creating, setCreating] = useState(false);
  const locations = useLocations();

  const statuses = params.getAll('status');
  const overdue = params.get('overdue') === 'true';
  const locationId = params.get('locationId') ?? '';
  const assetId = params.get('assetId') ?? '';
  const workType = (params.get('workType') ?? '') as WorkType | '';
  const dueFrom = params.get('dueFrom') ?? '';
  const dueTo = params.get('dueTo') ?? '';
  const page = Number(params.get('page') ?? 0);
  const noFilter = statuses.length === 0 && !overdue && params.get('view') !== 'all';
  // Technicians land on their outstanding work by default.
  const effectiveStatuses = noFilter && mine ? ['ASSIGNED', 'IN_PROGRESS', 'ON_HOLD', 'SUBMITTED'] : statuses;

  const setParam = (key: string, value: string | string[] | null) => {
    const next = new URLSearchParams(params);
    next.delete(key);
    if (Array.isArray(value)) value.forEach((v) => next.append(key, v));
    else if (value) next.set(key, value);
    if (key !== 'page') next.delete('page');
    setParams(next, { replace: true });
  };

  const applyQuick = (key: (typeof QUICK_FILTERS)[number]['key']) => {
    const next = new URLSearchParams(params);
    ['status', 'overdue', 'view', 'page', 'dueFrom', 'dueTo'].forEach((k) => next.delete(k));
    const f = QUICK_FILTERS.find((q) => q.key === key)!;
    if ('statuses' in f) f.statuses.forEach((s) => next.append('status', s));
    if ('overdue' in f) next.set('overdue', 'true');
    if (key === 'all') next.set('view', 'all');
    setParams(next, { replace: true });
  };

  const activeQuick = QUICK_FILTERS.find((f) => {
    if (f.key === 'overdue') return overdue;
    if (f.key === 'all') return params.get('view') === 'all';
    if ('statuses' in f) return !overdue && [...f.statuses].sort().join() === [...effectiveStatuses].sort().join();
    return false;
  })?.key;

  const query = useQuery({
    queryKey: ['work-orders', { statuses: effectiveStatuses, overdue, locationId, assetId, workType, dueFrom, dueTo, search: debounced, page, mine }],
    queryFn: () =>
      workOrderApi.list({
        status: effectiveStatuses.length ? effectiveStatuses : undefined,
        overdue: overdue || undefined,
        locationId: locationId || undefined,
        assetId: assetId || undefined,
        workType: workType || undefined,
        dueFrom: dueFrom || undefined,
        dueTo: dueTo || undefined,
        search: debounced || undefined,
        page,
        size: 20,
      }),
    placeholderData: keepPreviousData,
  });

  return (
    <>
      <PageHeader
        title={mine ? 'My work' : 'Work orders'}
        subtitle={mine ? 'Work assigned to you' : 'Maintenance, inspection and repair work across your locations'}
        actions={
          can(user, 'createWorkOrders') && (
            <Button variant="primary" onClick={() => setCreating(true)}>
              + New work order
            </Button>
          )
        }
      />
      <Card>
        <div className="segmented" role="group" aria-label="Quick filters">
          {QUICK_FILTERS.filter((f) => !(mine && f.key === 'review')).map((f) => (
            <button key={f.key} type="button" className={activeQuick === f.key ? 'active' : ''} aria-pressed={activeQuick === f.key} onClick={() => applyQuick(f.key)}>
              {f.label}
            </button>
          ))}
        </div>
        <div className="filters">
          <input
            type="search"
            className="filter-search"
            placeholder="Search title or WO number"
            aria-label="Search work orders"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setParam('search', e.target.value);
            }}
          />
          <select aria-label="Status" value={statuses.length === 1 ? statuses[0] : ''} onChange={(e) => setParam('status', e.target.value ? [e.target.value] : null)}>
            <option value="">Any status</option>
            {WORK_ORDER_STATUSES.map((s) => (
              <option key={s} value={s}>
                {STATUS_LABELS[s]}
              </option>
            ))}
          </select>
          <select aria-label="Work type" value={workType} onChange={(e) => setParam('workType', e.target.value)}>
            <option value="">All types</option>
            {WORK_TYPES.map((t) => (
              <option key={t} value={t}>
                {WORK_TYPE_LABELS[t]}
              </option>
            ))}
          </select>
          {(locations.data?.length ?? 0) > 1 && (
            <select aria-label="Location" value={locationId} onChange={(e) => setParam('locationId', e.target.value)}>
              <option value="">All locations</option>
              {locations.data?.map((l) => (
                <option key={l.id} value={l.id}>
                  {l.name}
                </option>
              ))}
            </select>
          )}
          {(assetId || dueFrom) && (
            <Button
              size="sm"
              variant="ghost"
              onClick={() => {
                const next = new URLSearchParams(params);
                ['assetId', 'dueFrom', 'dueTo'].forEach((k) => next.delete(k));
                setParams(next, { replace: true });
              }}
            >
              Clear {assetId ? 'asset' : 'date'} filter ×
            </Button>
          )}
        </div>
        {query.isLoading ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} onRetry={() => void query.refetch()} />
        ) : query.data && query.data.items.length > 0 ? (
          <>
            <WorkOrderTable items={query.data.items} />
            <Pagination page={query.data.page} totalPages={query.data.totalPages} totalItems={query.data.totalItems} onChange={(p) => setParam('page', String(p))} />
          </>
        ) : (
          <EmptyState
            title={mine ? 'No work assigned to you here' : 'No work orders match'}
            message={mine ? 'New assignments will appear in this list.' : 'Try another filter, or create a work order.'}
          />
        )}
      </Card>
      {creating && <WorkOrderFormModal open onClose={() => setCreating(false)} onCreated={(wo) => navigate(`/work-orders/${wo.id}`)} />}
    </>
  );
}
