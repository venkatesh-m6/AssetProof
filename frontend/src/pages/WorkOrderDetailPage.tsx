import { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { workOrderApi } from '../services/api';
import { useCurrentUser } from '../features/auth/AuthContext';
import { WorkOrderActions } from '../features/workorders/WorkOrderActions';
import { ChecklistPanel, changedResults, checklistProblems, draftFrom, type Draft } from '../features/inspections/ChecklistPanel';
import { HistoryList } from '../features/assets/HistoryList';
import { WorkOrderTable } from '../components/WorkOrderTable';
import { useToast } from '../components/Toast';
import { Badge, Button, Card, DetailList, ErrorState, InlineError, Loading, OverdueBadge, PageHeader, PriorityBadge, StatusBadge } from '../components/ui';
import { formatDate, formatDateTime, WORK_TYPE_LABELS, workOrderNumber } from '../utils/format';

/** Work-order details (SRS 12.2): instructions, asset, assignment, notes, checklist, submission and review. */
export function WorkOrderDetailPage() {
  const { id = '' } = useParams();
  const user = useCurrentUser();
  const navigate = useNavigate();
  const notify = useToast();
  const queryClient = useQueryClient();
  const query = useQuery({ queryKey: ['work-order', id], queryFn: () => workOrderApi.get(id) });
  const [draft, setDraft] = useState<Draft>({});
  const [note, setNote] = useState('');

  const detail = query.data;
  useEffect(() => {
    if (detail) setDraft(draftFrom(detail.checklist));
  }, [detail]);

  const pending = useMemo(() => (detail ? changedResults(detail.checklist, draft) : []), [detail, draft]);
  const problems = useMemo(() => (detail ? checklistProblems(detail.checklist, draft) : []), [detail, draft]);

  const saveResults = useMutation({
    mutationFn: () => workOrderApi.saveResults(id, pending),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['work-order', id] });
      notify('Checklist results saved');
    },
    onError: (e) => notify(e instanceof Error ? e.message : 'Could not save results', 'error'),
  });
  const addNote = useMutation({
    mutationFn: () => workOrderApi.addNote(id, note.trim()),
    onSuccess: () => {
      setNote('');
      void queryClient.invalidateQueries({ queryKey: ['work-order', id] });
    },
  });

  if (query.isLoading) return <Loading />;
  if (query.error || !detail) return <ErrorState error={query.error} onRetry={() => void query.refetch()} />;
  const wo = detail.workOrder;
  const allowed = new Set(detail.allowedActions);
  const editableChecklist = allowed.has('RECORD_RESULTS');
  const isTech = user.role === 'TECHNICIAN';

  return (
    <>
      <PageHeader
        breadcrumb={<Link to={isTech ? '/my-work' : '/work-orders'}>{isTech ? 'My work' : 'Work orders'}</Link>}
        title={
          <>
            <span className="title-code">{workOrderNumber(wo.workOrderNumber)}</span> {wo.title}
          </>
        }
        subtitle={
          <span className="badge-row">
            <StatusBadge status={wo.status} />
            {wo.overdue && <OverdueBadge />}
            <PriorityBadge priority={wo.priority} />
            <Badge tone="neutral">{WORK_TYPE_LABELS[wo.workType]}</Badge>
            {wo.inspectionOutcome && <Badge tone={wo.inspectionOutcome === 'FAILED' ? 'danger' : 'success'}>Inspection {wo.inspectionOutcome.toLowerCase()}</Badge>}
            {wo.reopenCount > 0 && <Badge tone="warning">Reopened {wo.reopenCount}×</Badge>}
          </span>
        }
      />

      <WorkOrderActions detail={detail} pendingResults={pending} checklistProblems={problems} onRepairCreated={(r) => navigate(`/work-orders/${r.id}`)} />

      {wo.status === 'IN_PROGRESS' && detail.reviews.length > 0 && detail.reviews[detail.reviews.length - 1].decision !== 'APPROVED' && (
        <div className="alert alert-warning">
          <strong>
            {detail.reviews[detail.reviews.length - 1].decision === 'RETURNED' ? 'Returned for correction' : 'Reopened'} by{' '}
            {detail.reviews[detail.reviews.length - 1].reviewerName}:
          </strong>{' '}
          {detail.reviews[detail.reviews.length - 1].comments}
        </div>
      )}

      <div className="detail-grid">
        <Card title="Work instructions">
          {wo.description ? <p className="description">{wo.description}</p> : <p className="muted">No instructions provided.</p>}
          <DetailList
            items={[
              {
                label: 'Asset',
                value: (
                  <Link to={`/assets/${wo.assetId}`} className="primary-link">
                    {wo.assetCode} · {wo.assetName}
                  </Link>
                ),
              },
              { label: 'Location', value: wo.locationName },
              { label: 'Due date', value: formatDate(wo.dueDate) },
              { label: 'Assigned technician', value: wo.assignedToName ?? 'Unassigned' },
              {
                label: 'Source',
                value: wo.source === 'SCHEDULED' ? `Generated by schedule (occurrence ${formatDate(wo.scheduledOccurrenceDate)})` : `Created by ${wo.createdByName ?? '—'}`,
              },
              {
                label: 'Raised from',
                value: wo.originWorkOrderId ? (
                  <Link to={`/work-orders/${wo.originWorkOrderId}`} className="primary-link">
                    Failed inspection
                  </Link>
                ) : undefined,
              },
              { label: 'Submitted', value: wo.submittedAt && `${formatDateTime(wo.submittedAt)} by ${wo.submittedByName}` },
              { label: 'Completed', value: wo.completedAt && formatDateTime(wo.completedAt) },
            ]}
          />
          {wo.completionNotes && (
            <div className="quote">
              <div className="quote-label">Completion notes</div>
              {wo.completionNotes}
            </div>
          )}
        </Card>

        {detail.checklist.length > 0 && (
          <Card title="Inspection checklist">
            <ChecklistPanel
              items={detail.checklist}
              editable={editableChecklist}
              draft={draft}
              onDraftChange={setDraft}
              onSave={() => saveResults.mutate()}
              saving={saveResults.isPending}
            />
          </Card>
        )}

        <Card title="Progress notes">
          {detail.notes.length === 0 && <p className="muted">No notes yet.</p>}
          <ul className="notes">
            {detail.notes.map((n) => (
              <li key={n.id}>
                <div className="note-meta">
                  <strong>{n.authorName}</strong> · {formatDateTime(n.createdAt)}
                </div>
                <p>{n.note}</p>
              </li>
            ))}
          </ul>
          {allowed.has('ADD_NOTE') && (
            <form
              className="note-form"
              onSubmit={(e) => {
                e.preventDefault();
                if (note.trim()) addNote.mutate();
              }}
            >
              <textarea aria-label="Add a progress note" placeholder="Add a progress note" value={note} maxLength={5000} rows={2} onChange={(e) => setNote(e.target.value)} />
              <Button type="submit" size="sm" loading={addNote.isPending} disabled={!note.trim()}>
                Add note
              </Button>
              <InlineError error={addNote.error} />
            </form>
          )}
        </Card>

        {(detail.submissions.length > 0 || detail.reviews.length > 0) && (
          <Card title="Submissions and reviews">
            <ol className="timeline">
              {[
                ...detail.submissions.map((s) => ({ at: s.submittedAt, key: s.id, title: `Submitted by ${s.submittedByName}`, body: s.completionNotes, tone: 'web' })),
                ...detail.reviews.map((r) => ({
                  at: r.reviewedAt,
                  key: r.id,
                  title: `${r.decision === 'APPROVED' ? 'Approved' : r.decision === 'RETURNED' ? 'Returned' : 'Reopened'} by ${r.reviewerName}`,
                  body: r.comments,
                  tone: r.decision === 'APPROVED' ? 'success' : 'danger',
                })),
              ]
                .sort((a, b) => a.at.localeCompare(b.at))
                .map((e) => (
                  <li key={e.key} className={`timeline-item timeline-${e.tone}`}>
                    <div className="timeline-head">
                      <strong>{e.title}</strong>
                      <span className="timeline-meta">{formatDateTime(e.at)}</span>
                    </div>
                    {e.body && <p>{e.body}</p>}
                  </li>
                ))}
            </ol>
          </Card>
        )}

        {detail.repairWorkOrders.length > 0 && (
          <Card title="Repair work orders" className="span-2">
            <WorkOrderTable items={detail.repairWorkOrders} compact />
          </Card>
        )}

        <Card title="Activity" className="span-2">
          {detail.timeline.length > 0 ? <HistoryList entries={[...detail.timeline].reverse()} linkWorkOrders={false} /> : <p className="muted">No activity yet.</p>}
          <Button size="sm" variant="ghost" onClick={() => void query.refetch()}>
            Refresh
          </Button>
        </Card>
      </div>
    </>
  );
}
