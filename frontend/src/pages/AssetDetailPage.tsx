import { useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { assetApi, scheduleApi, workOrderApi } from '../services/api';
import { useCurrentUser } from '../features/auth/AuthContext';
import { AssetFormModal } from '../features/assets/AssetForm';
import { HistoryList } from '../features/assets/HistoryList';
import { ScheduleFormModal } from '../features/schedules/ScheduleForm';
import { WorkOrderFormModal } from '../features/workorders/WorkOrderForm';
import { ScheduleTable } from '../features/schedules/ScheduleTable';
import { WorkOrderTable } from '../components/WorkOrderTable';
import { useToast } from '../components/Toast';
import {
  AssetStatusBadge,
  Button,
  Card,
  ConfirmDialog,
  DetailList,
  EmptyState,
  ErrorState,
  Loading,
  PageHeader,
  Pagination,
  TextArea,
} from '../components/ui';
import { can } from '../utils/permissions';
import { formatDate } from '../utils/format';
import type { AssetStatus } from '../types/api';

type StatusAction = { target: AssetStatus; title: string; message: string; label: string; danger: boolean };

const STATUS_ACTIONS: Record<string, StatusAction> = {
  retire: {
    target: 'RETIRED',
    title: 'Retire asset',
    message: 'Retiring pauses all of this asset’s maintenance schedules, so no new scheduled work is generated. Its work orders, inspections and history are kept.',
    label: 'Retire asset',
    danger: true,
  },
  deactivate: {
    target: 'DEACTIVATED',
    title: 'Deactivate asset',
    message: 'Deactivated assets cannot receive new work or generate scheduled work. History is kept and you can reactivate it later.',
    label: 'Deactivate',
    danger: true,
  },
  reactivate: {
    target: 'ACTIVE',
    title: 'Reactivate asset',
    message: 'The asset becomes active again. Paused schedules stay paused until you resume them.',
    label: 'Reactivate',
    danger: false,
  },
};

/** Asset details with schedules, related work and service history (SRS 12.2 Asset Details). */
export function AssetDetailPage() {
  const { id = '' } = useParams();
  const user = useCurrentUser();
  const notify = useToast();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState(false);
  const [addingSchedule, setAddingSchedule] = useState(false);
  const [addingWork, setAddingWork] = useState(false);
  const [statusAction, setStatusAction] = useState<StatusAction | null>(null);
  const [reason, setReason] = useState('');
  const [historyPage, setHistoryPage] = useState(0);

  const asset = useQuery({ queryKey: ['asset', id], queryFn: () => assetApi.get(id) });
  const isTech = user.role === 'TECHNICIAN';
  const schedules = useQuery({ queryKey: ['schedules', { assetId: id }], queryFn: () => scheduleApi.list({ assetId: id, size: 50 }), enabled: !isTech });
  const workOrders = useQuery({
    queryKey: ['work-orders', { assetId: id, recent: true }],
    queryFn: () => workOrderApi.list({ assetId: id, size: 10, sort: 'newest' }),
  });
  const history = useQuery({ queryKey: ['asset-history', id, historyPage], queryFn: () => assetApi.history(id, historyPage, 20) });

  const statusMutation = useMutation({
    mutationFn: (a: StatusAction) => assetApi.setStatus(id, a.target, reason.trim() || undefined),
    onSuccess: (updated) => {
      queryClient.setQueryData(['asset', id], updated);
      void queryClient.invalidateQueries({ queryKey: ['schedules'] });
      void queryClient.invalidateQueries({ queryKey: ['asset-history', id] });
      void queryClient.invalidateQueries({ queryKey: ['assets'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      notify(`Asset is now ${updated.status.toLowerCase()}`);
      setStatusAction(null);
      setReason('');
    },
  });

  if (asset.isLoading) return <Loading />;
  if (asset.error || !asset.data) return <ErrorState error={asset.error} onRetry={() => void asset.refetch()} />;
  const a = asset.data;
  const canManage = can(user, 'manageAssets');
  const active = a.status === 'ACTIVE';

  return (
    <>
      <PageHeader
        breadcrumb={<Link to="/assets">Assets</Link>}
        title={
          <>
            {a.name} <span className="title-code">{a.assetCode}</span>
          </>
        }
        subtitle={
          <>
            <AssetStatusBadge status={a.status} /> · {a.category} · {a.locationName}
          </>
        }
        actions={
          canManage && (
            <>
              {active && (
                <Button variant="primary" onClick={() => setAddingWork(true)}>
                  New work order
                </Button>
              )}
              <Button onClick={() => setEditing(true)}>Edit</Button>
              {active && <Button onClick={() => setStatusAction(STATUS_ACTIONS.deactivate)}>Deactivate</Button>}
              {a.status !== 'RETIRED' && (
                <Button variant="danger" onClick={() => setStatusAction(STATUS_ACTIONS.retire)}>
                  Retire
                </Button>
              )}
              {!active && <Button onClick={() => setStatusAction(STATUS_ACTIONS.reactivate)}>Reactivate</Button>}
            </>
          )
        }
      />

      {a.status === 'RETIRED' && (
        <div className="alert alert-info">This asset is retired. Its schedules are paused and it generates no new work. History is preserved below.</div>
      )}

      <div className="detail-grid">
        <Card title="Equipment information">
          <DetailList
            items={[
              { label: 'Asset code', value: <span className="mono">{a.assetCode}</span> },
              { label: 'Category', value: a.category },
              { label: 'Location', value: a.locationName },
              { label: 'Manufacturer', value: a.manufacturer },
              { label: 'Model', value: a.model },
              { label: 'Serial number', value: a.serialNumber },
              { label: 'Purchase date', value: a.purchaseDate && formatDate(a.purchaseDate) },
              { label: 'Installation date', value: a.installationDate && formatDate(a.installationDate) },
              { label: 'Warranty ends', value: a.warrantyEndDate && formatDate(a.warrantyEndDate) },
              { label: 'Supplier', value: a.supplier },
            ]}
          />
          {a.description && <p className="description">{a.description}</p>}
        </Card>

        {!isTech && (
          <Card
            title="Maintenance schedules"
            actions={
              can(user, 'manageSchedules') &&
              active && (
                <Button size="sm" onClick={() => setAddingSchedule(true)}>
                  + Add schedule
                </Button>
              )
            }
          >
            {schedules.isLoading ? (
              <Loading />
            ) : schedules.error ? (
              <ErrorState error={schedules.error} />
            ) : schedules.data && schedules.data.items.length > 0 ? (
              <ScheduleTable items={schedules.data.items} hideAsset />
            ) : (
              <EmptyState title="No schedules" message={active ? 'Add a recurring schedule to generate maintenance work automatically.' : undefined} />
            )}
          </Card>
        )}

        <Card title={isTech ? 'My work on this asset' : 'Related work orders'} className="span-2" actions={<Link to={`/${isTech ? 'my-work' : 'work-orders'}?assetId=${a.id}`}>View all</Link>}>
          {workOrders.isLoading ? (
            <Loading />
          ) : workOrders.error ? (
            <ErrorState error={workOrders.error} />
          ) : workOrders.data && workOrders.data.items.length > 0 ? (
            <WorkOrderTable items={workOrders.data.items} showLocation={false} />
          ) : (
            <EmptyState title="No work orders yet" />
          )}
        </Card>

        <Card title="Service history" className="span-2">
          {history.isLoading ? (
            <Loading />
          ) : history.error ? (
            <ErrorState error={history.error} />
          ) : history.data && history.data.items.length > 0 ? (
            <>
              <HistoryList entries={history.data.items} />
              <Pagination page={history.data.page} totalPages={history.data.totalPages} totalItems={history.data.totalItems} onChange={setHistoryPage} />
            </>
          ) : (
            <EmptyState title="No history yet" />
          )}
        </Card>
      </div>

      {editing && <AssetFormModal open asset={a} onClose={() => setEditing(false)} onSaved={() => notify('Asset updated')} />}
      {addingSchedule && <ScheduleFormModal open assetId={a.id} onClose={() => setAddingSchedule(false)} />}
      {addingWork && <WorkOrderFormModal open assetId={a.id} onClose={() => setAddingWork(false)} onCreated={() => notify('Work order created')} />}
      {statusAction && (
        <ConfirmDialog
          open
          title={statusAction.title}
          message={statusAction.message}
          confirmLabel={statusAction.label}
          danger={statusAction.danger}
          loading={statusMutation.isPending}
          error={statusMutation.error}
          onClose={() => {
            setStatusAction(null);
            statusMutation.reset();
          }}
          onConfirm={() => statusMutation.mutate(statusAction)}
        >
          <TextArea label="Reason (optional)" value={reason} onChange={(e) => setReason(e.target.value)} maxLength={1000} />
        </ConfirmDialog>
      )}
    </>
  );
}
