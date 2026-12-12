import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { assetApi, workOrderApi, type WorkOrderInput } from '../../services/api';
import { ApiError } from '../../services/http';
import type { WorkOrder } from '../../types/api';
import { useTechnicians } from '../../hooks/useData';
import { Button, InlineError, Modal, SelectInput, TextArea, TextInput } from '../../components/ui';
import { addDays, humanize, PRIORITIES, todayIn, WORK_TYPE_LABELS, WORK_TYPES } from '../../utils/format';
import { ChecklistEditor } from '../inspections/ChecklistEditor';
import { useCurrentUser } from '../auth/AuthContext';

/** Manual work-order creation (FR-008). */
export function WorkOrderFormModal({
  open,
  onClose,
  assetId,
  onCreated,
}: {
  open: boolean;
  onClose: () => void;
  assetId?: string;
  onCreated?: (wo: WorkOrder) => void;
}) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const today = todayIn(user.organisationTimezone);
  const [form, setForm] = useState<WorkOrderInput>({
    assetId: assetId ?? '',
    workType: 'CORRECTIVE_MAINTENANCE',
    title: '',
    description: '',
    priority: 'MEDIUM',
    dueDate: addDays(today, 7),
    checklistItems: [],
  });
  const set = <K extends keyof WorkOrderInput>(k: K, v: WorkOrderInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const assets = useQuery({
    queryKey: ['assets', 'picker'],
    queryFn: () => assetApi.list({ status: 'ACTIVE', size: 100 }),
    enabled: !assetId,
  });
  const asset = useQuery({ queryKey: ['asset', form.assetId], queryFn: () => assetApi.get(form.assetId), enabled: !!form.assetId });
  const technicians = useTechnicians(asset.data?.locationId);

  const mutation = useMutation({
    mutationFn: workOrderApi.create,
    onSuccess: (wo) => {
      void queryClient.invalidateQueries({ queryKey: ['work-orders'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      void queryClient.invalidateQueries({ queryKey: ['asset-history'] });
      onCreated?.(wo);
      onClose();
    },
  });
  const fieldErrors = mutation.error instanceof ApiError ? mutation.error.fieldErrors() : {};
  const isInspection = form.workType === 'INSPECTION';
  const checklistOk = !isInspection || (form.checklistItems ?? []).some((i) => i.description.trim());

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    mutation.mutate({
      ...form,
      title: form.title.trim(),
      description: form.description?.trim() || undefined,
      assignedTo: form.assignedTo || undefined,
      checklistItems: isInspection ? (form.checklistItems ?? []).filter((i) => i.description.trim()) : undefined,
    });
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title="New work order"
      wide
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" form="wo-form" variant="primary" loading={mutation.isPending} disabled={!form.assetId || !form.title.trim() || !form.dueDate || !checklistOk}>
            Create work order
          </Button>
        </>
      }
    >
      <form id="wo-form" onSubmit={onSubmit} noValidate className="form-stack">
        {!assetId && (
          <SelectInput
            label="Asset"
            required
            value={form.assetId}
            onChange={(e) => {
              set('assetId', e.target.value);
              set('assignedTo', undefined);
            }}
            placeholder={assets.isLoading ? 'Loading assets…' : 'Select an active asset'}
            options={(assets.data?.items ?? []).map((a) => ({ value: a.id, label: `${a.assetCode} — ${a.name} (${a.locationName ?? ''})` }))}
          />
        )}
        <div className="form-row">
          <SelectInput label="Work type" required value={form.workType} onChange={(e) => set('workType', e.target.value as WorkOrderInput['workType'])} options={WORK_TYPES.map((t) => ({ value: t, label: WORK_TYPE_LABELS[t] }))} />
          <SelectInput label="Priority" required value={form.priority} onChange={(e) => set('priority', e.target.value as WorkOrderInput['priority'])} options={PRIORITIES.map((p) => ({ value: p, label: humanize(p) }))} />
        </div>
        <TextInput label="Title" required value={form.title} onChange={(e) => set('title', e.target.value)} maxLength={200} error={fieldErrors.title} placeholder="e.g. Replace leaking valve" />
        <TextArea label="Work instructions" value={form.description ?? ''} onChange={(e) => set('description', e.target.value)} maxLength={5000} />
        <div className="form-row">
          <TextInput label="Due date" type="date" required value={form.dueDate} onChange={(e) => set('dueDate', e.target.value)} error={fieldErrors.dueDate} />
          <SelectInput
            label="Assign technician"
            value={form.assignedTo ?? ''}
            onChange={(e) => set('assignedTo', e.target.value || undefined)}
            placeholder={form.assetId ? 'Assign later' : 'Select an asset first'}
            disabled={!form.assetId}
            options={(technicians.data ?? []).map((t) => ({ value: t.id, label: t.fullName }))}
          />
        </div>
        {isInspection && <ChecklistEditor items={form.checklistItems ?? []} onChange={(items) => set('checklistItems', items)} />}
        <InlineError error={mutation.error} />
      </form>
    </Modal>
  );
}
