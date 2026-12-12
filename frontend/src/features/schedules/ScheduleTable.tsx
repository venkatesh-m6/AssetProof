import { useState } from 'react';
import { Link } from 'react-router-dom';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { scheduleApi } from '../../services/api';
import type { Schedule } from '../../types/api';
import { Badge, Button } from '../../components/ui';
import { useToast } from '../../components/Toast';
import { formatDate, frequencyLabel, WORK_TYPE_LABELS } from '../../utils/format';
import { can } from '../../utils/permissions';
import { useCurrentUser } from '../auth/AuthContext';
import { ScheduleFormModal } from './ScheduleForm';

/** Schedule list with pause/resume and edit (SRS 12.2 Schedule Management). */
export function ScheduleTable({ items, hideAsset = false }: { items: Schedule[]; hideAsset?: boolean }) {
  const user = useCurrentUser();
  const notify = useToast();
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<Schedule | null>(null);
  const toggle = useMutation({
    mutationFn: (s: Schedule) => (s.status === 'ACTIVE' ? scheduleApi.pause(s.id) : scheduleApi.resume(s.id)),
    onSuccess: (s) => {
      void queryClient.invalidateQueries({ queryKey: ['schedules'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      void queryClient.invalidateQueries({ queryKey: ['asset-history'] });
      notify(s.status === 'ACTIVE' ? `Schedule resumed. Next due ${formatDate(s.nextDueDate)}` : 'Schedule paused');
    },
    onError: (e) => notify(e instanceof Error ? e.message : 'Could not update schedule', 'error'),
  });
  const canManage = can(user, 'manageSchedules');

  return (
    <>
      <div className="table-wrap">
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Schedule</th>
              {!hideAsset && <th scope="col">Asset</th>}
              <th scope="col">Frequency</th>
              <th scope="col">Next due</th>
              <th scope="col">Status</th>
              {canManage && <th scope="col"><span className="sr-only">Actions</span></th>}
            </tr>
          </thead>
          <tbody>
            {items.map((s) => (
              <tr key={s.id}>
                <td>
                  <strong>{s.name}</strong>
                  <div className="cell-sub">
                    {WORK_TYPE_LABELS[s.workType]}
                    {s.workType === 'INSPECTION' && ` · ${s.checklistItems.length} checklist items`}
                    {s.defaultAssigneeName && ` · auto-assigned to ${s.defaultAssigneeName}`}
                  </div>
                </td>
                {!hideAsset && (
                  <td>
                    <Link to={`/assets/${s.assetId}`} className="primary-link mono">
                      {s.assetCode}
                    </Link>
                    <div className="cell-sub">
                      {s.assetName} · {s.locationName}
                    </div>
                  </td>
                )}
                <td>{frequencyLabel(s.frequencyType, s.intervalValue)}</td>
                <td className="nowrap">{formatDate(s.nextDueDate)}</td>
                <td>
                  {s.status === 'ACTIVE' ? (
                    <Badge tone="success">Active</Badge>
                  ) : (
                    <Badge tone="warning">{s.pauseReason === 'ASSET_RETIRED' ? 'Paused (asset retired)' : 'Paused'}</Badge>
                  )}
                </td>
                {canManage && (
                  <td className="row-actions">
                    <Button size="sm" variant="ghost" onClick={() => setEditing(s)}>
                      Edit
                    </Button>
                    <Button size="sm" loading={toggle.isPending && toggle.variables?.id === s.id} onClick={() => toggle.mutate(s)}>
                      {s.status === 'ACTIVE' ? 'Pause' : 'Resume'}
                    </Button>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {editing && <ScheduleFormModal open schedule={editing} onClose={() => setEditing(null)} />}
    </>
  );
}
