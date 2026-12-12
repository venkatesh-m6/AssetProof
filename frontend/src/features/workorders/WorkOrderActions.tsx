import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { workOrderApi, type ResultInput } from '../../services/api';
import type { Priority, WorkOrder, WorkOrderAction, WorkOrderDetail } from '../../types/api';
import { useTechnicians } from '../../hooks/useData';
import { Button, InlineError, Modal, SelectInput, TextArea, TextInput } from '../../components/ui';
import { useToast } from '../../components/Toast';
import { addDays, humanize, PRIORITIES, todayIn } from '../../utils/format';
import { useCurrentUser } from '../auth/AuthContext';

type Dialog = 'assign' | 'edit' | 'hold' | 'submit' | 'review' | 'reopen' | 'cancel' | 'repair' | null;

/**
 * Action bar for a work order. Only actions the backend reports as allowed are shown
 * (it also re-validates every request).
 */
export function WorkOrderActions({
  detail,
  pendingResults,
  checklistProblems,
  onRepairCreated,
}: {
  detail: WorkOrderDetail;
  pendingResults: ResultInput[];
  checklistProblems: string[];
  onRepairCreated: (wo: WorkOrder) => void;
}) {
  const wo = detail.workOrder;
  const user = useCurrentUser();
  const notify = useToast();
  const queryClient = useQueryClient();
  const [dialog, setDialog] = useState<Dialog>(null);
  const [text, setText] = useState('');
  const [technicianId, setTechnicianId] = useState('');
  const [decision, setDecision] = useState<'APPROVE' | 'RETURN'>('APPROVE');
  const [edit, setEdit] = useState({ title: wo.title, description: wo.description ?? '', priority: wo.priority, dueDate: wo.dueDate });
  const [repair, setRepair] = useState({ title: '', priority: 'HIGH' as Priority, dueDate: addDays(todayIn(user.organisationTimezone), 3), assignedTo: '' });
  const allowed = new Set<WorkOrderAction>(detail.allowedActions);
  const technicians = useTechnicians(wo.locationId, allowed.has('ASSIGN') || allowed.has('CREATE_REPAIR'));

  const refresh = () => {
    void queryClient.invalidateQueries({ queryKey: ['work-order', wo.id] });
    void queryClient.invalidateQueries({ queryKey: ['work-orders'] });
    void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
    void queryClient.invalidateQueries({ queryKey: ['asset-history', wo.assetId] });
  };

  const mutation = useMutation({
    mutationFn: async (action: Exclude<Dialog, null> | 'start'): Promise<{ message: string; repair?: WorkOrder }> => {
      switch (action) {
        case 'start':
          await workOrderApi.start(wo.id);
          return { message: wo.status === 'ON_HOLD' ? 'Work resumed' : 'Work started' };
        case 'assign':
          await workOrderApi.assign(wo.id, technicianId);
          return { message: 'Technician assigned' };
        case 'edit':
          await workOrderApi.update(wo.id, { ...edit, title: edit.title.trim(), description: edit.description.trim() || undefined });
          return { message: 'Work order updated' };
        case 'hold':
          await workOrderApi.hold(wo.id, text.trim());
          return { message: 'Work put on hold' };
        case 'submit':
          await workOrderApi.submit(wo.id, text.trim(), pendingResults.length ? pendingResults : undefined);
          return { message: 'Submitted for manager review' };
        case 'review':
          await workOrderApi.review(wo.id, decision, text.trim() || undefined);
          return { message: decision === 'APPROVE' ? 'Approved and closed' : 'Returned to the technician' };
        case 'reopen':
          await workOrderApi.reopen(wo.id, text.trim());
          return { message: 'Work reopened' };
        case 'cancel':
          await workOrderApi.cancel(wo.id, text.trim());
          return { message: 'Work order cancelled' };
        case 'repair': {
          const created = await workOrderApi.createRepair(wo.id, {
            title: repair.title.trim() || undefined,
            priority: repair.priority,
            dueDate: repair.dueDate,
            assignedTo: repair.assignedTo || undefined,
          });
          return { message: `Repair WO-${created.workOrderNumber} created`, repair: created };
        }
      }
    },
    onSuccess: (result) => {
      refresh();
      notify(result.message);
      close();
      if (result.repair) onRepairCreated(result.repair);
    },
    onError: (e, action) => {
      if (action === 'start') notify(e instanceof Error ? e.message : 'Could not start work', 'error');
    },
  });

  const open = (d: Exclude<Dialog, null>) => {
    mutation.reset();
    setText('');
    setDecision('APPROVE');
    setTechnicianId(wo.assignedTo ?? '');
    setEdit({ title: wo.title, description: wo.description ?? '', priority: wo.priority, dueDate: wo.dueDate });
    setDialog(d);
  };
  const close = () => setDialog(null);
  const act = () => dialog && mutation.mutate(dialog);

  const footer = (label: string, disabled = false, danger = false) => (
    <>
      <Button onClick={close}>Cancel</Button>
      <Button variant={danger ? 'danger' : 'primary'} onClick={act} loading={mutation.isPending} disabled={disabled}>
        {label}
      </Button>
    </>
  );

  if (allowed.size === 0 || (allowed.size === 1 && allowed.has('ADD_NOTE'))) return null;

  return (
    <>
      <div className="action-bar">
        {allowed.has('START') && (
          <Button variant="primary" loading={mutation.isPending && mutation.variables === 'start'} onClick={() => mutation.mutate('start')}>
            {wo.status === 'ON_HOLD' ? 'Resume work' : 'Start work'}
          </Button>
        )}
        {allowed.has('SUBMIT') && (
          <Button variant="primary" onClick={() => open('submit')}>
            Submit for review
          </Button>
        )}
        {allowed.has('REVIEW') && (
          <Button variant="primary" onClick={() => open('review')}>
            Review submission
          </Button>
        )}
        {allowed.has('CREATE_REPAIR') && (
          <Button variant="primary" onClick={() => open('repair')}>
            Create repair work order
          </Button>
        )}
        {allowed.has('ASSIGN') && <Button onClick={() => open('assign')}>{wo.assignedTo ? 'Reassign' : 'Assign technician'}</Button>}
        {allowed.has('HOLD') && <Button onClick={() => open('hold')}>Put on hold</Button>}
        {allowed.has('EDIT') && <Button onClick={() => open('edit')}>Edit</Button>}
        {allowed.has('REOPEN') && <Button onClick={() => open('reopen')}>Reopen</Button>}
        {allowed.has('CANCEL') && (
          <Button variant="ghost" onClick={() => open('cancel')}>
            Cancel work order
          </Button>
        )}
      </div>

      <Modal open={dialog === 'assign'} title={wo.assignedTo ? 'Reassign technician' : 'Assign technician'} onClose={close} footer={footer('Assign', !technicianId || technicianId === wo.assignedTo)}>
        <SelectInput
          label="Technician"
          required
          value={technicianId}
          onChange={(e) => setTechnicianId(e.target.value)}
          placeholder={technicians.isLoading ? 'Loading…' : 'Select a technician'}
          options={(technicians.data ?? []).map((t) => ({ value: t.id, label: t.fullName }))}
          hint="Only active technicians authorised for this location are listed."
        />
        {technicians.data?.length === 0 && <p className="hint">No technicians are assigned to this location yet. An Admin can add them under Users.</p>}
        <InlineError error={mutation.error} />
      </Modal>

      <Modal open={dialog === 'edit'} title="Edit work order" onClose={close} footer={footer('Save changes', !edit.title.trim() || !edit.dueDate)}>
        <div className="form-stack">
          <TextInput label="Title" required value={edit.title} maxLength={200} onChange={(e) => setEdit({ ...edit, title: e.target.value })} />
          <TextArea label="Work instructions" value={edit.description} maxLength={5000} onChange={(e) => setEdit({ ...edit, description: e.target.value })} />
          <div className="form-row">
            <SelectInput label="Priority" value={edit.priority} onChange={(e) => setEdit({ ...edit, priority: e.target.value as Priority })} options={PRIORITIES.map((p) => ({ value: p, label: humanize(p) }))} />
            <TextInput label="Due date" type="date" required value={edit.dueDate} onChange={(e) => setEdit({ ...edit, dueDate: e.target.value })} />
          </div>
          <InlineError error={mutation.error} />
        </div>
      </Modal>

      <Modal open={dialog === 'hold'} title="Put work on hold" onClose={close} footer={footer('Put on hold', !text.trim())}>
        <TextArea label="Reason" required value={text} onChange={(e) => setText(e.target.value)} maxLength={2000} placeholder="e.g. Waiting for spare part" />
        <InlineError error={mutation.error} />
      </Modal>

      <Modal open={dialog === 'submit'} title="Submit for review" onClose={close} footer={footer('Submit', !text.trim() || checklistProblems.length > 0)}>
        <p>A manager will review your work and either approve it or return it with comments.</p>
        {checklistProblems.length > 0 && (
          <div className="alert alert-warning">
            <strong>Complete the checklist first:</strong>
            <ul>
              {checklistProblems.map((p) => (
                <li key={p}>{p}</li>
              ))}
            </ul>
          </div>
        )}
        <TextArea label="Completion notes" required value={text} onChange={(e) => setText(e.target.value)} maxLength={5000} rows={4} placeholder="What did you do? Parts used, readings taken, follow-up needed…" />
        <InlineError error={mutation.error} />
      </Modal>

      <Modal open={dialog === 'review'} title="Review submission" onClose={close} footer={footer(decision === 'APPROVE' ? 'Approve and close' : 'Return for correction', decision === 'RETURN' && !text.trim(), decision === 'RETURN')}>
        {wo.completionNotes && (
          <div className="quote">
            <div className="quote-label">Technician’s completion notes</div>
            {wo.completionNotes}
          </div>
        )}
        {wo.inspectionOutcome === 'FAILED' && (
          <div className="alert alert-warning">This inspection has failed items. Approving records the inspection as completed with its failures; create a repair work order to fix them.</div>
        )}
        <div className="segmented" role="radiogroup" aria-label="Decision">
          <button type="button" role="radio" aria-checked={decision === 'APPROVE'} className={decision === 'APPROVE' ? 'active' : ''} onClick={() => setDecision('APPROVE')}>
            Approve
          </button>
          <button type="button" role="radio" aria-checked={decision === 'RETURN'} className={decision === 'RETURN' ? 'active' : ''} onClick={() => setDecision('RETURN')}>
            Return for correction
          </button>
        </div>
        <TextArea
          label={decision === 'RETURN' ? 'What needs to be corrected?' : 'Comments (optional)'}
          required={decision === 'RETURN'}
          value={text}
          onChange={(e) => setText(e.target.value)}
          maxLength={5000}
        />
        <InlineError error={mutation.error} />
      </Modal>

      <Modal open={dialog === 'reopen'} title="Reopen completed work" onClose={close} footer={footer('Reopen', !text.trim())}>
        <p>The work order returns to In progress. The original completion and review stay in its history.</p>
        <TextArea label="Reason" required value={text} onChange={(e) => setText(e.target.value)} maxLength={2000} />
        <InlineError error={mutation.error} />
      </Modal>

      <Modal open={dialog === 'cancel'} title="Cancel work order" onClose={close} footer={footer('Cancel work order', !text.trim(), true)}>
        <p>Cancelled work cannot be restarted. It stays in the asset’s history.</p>
        <TextArea label="Reason" required value={text} onChange={(e) => setText(e.target.value)} maxLength={2000} />
        <InlineError error={mutation.error} />
      </Modal>

      <Modal open={dialog === 'repair'} title="Create repair work order" onClose={close} footer={footer('Create repair', !repair.dueDate)}>
        <p>A separate repair work order is linked to this inspection. The failed results stay on the inspection.</p>
        <div className="form-stack">
          <TextInput label="Title" value={repair.title} maxLength={200} placeholder="Leave blank to use a generated title" onChange={(e) => setRepair({ ...repair, title: e.target.value })} />
          <div className="form-row form-row-3">
            <SelectInput label="Priority" value={repair.priority} onChange={(e) => setRepair({ ...repair, priority: e.target.value as Priority })} options={PRIORITIES.map((p) => ({ value: p, label: humanize(p) }))} />
            <TextInput label="Due date" type="date" required value={repair.dueDate} onChange={(e) => setRepair({ ...repair, dueDate: e.target.value })} />
            <SelectInput label="Technician" value={repair.assignedTo} onChange={(e) => setRepair({ ...repair, assignedTo: e.target.value })} placeholder="Assign later" options={(technicians.data ?? []).map((t) => ({ value: t.id, label: t.fullName }))} />
          </div>
          <InlineError error={mutation.error} />
        </div>
      </Modal>
    </>
  );
}
