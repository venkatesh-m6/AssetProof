import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { assetApi, scheduleApi, type ChecklistInput, type ScheduleInput } from '../../services/api';
import { ApiError } from '../../services/http';
import type { FrequencyType, Schedule } from '../../types/api';
import { useTechnicians } from '../../hooks/useData';
import { Button, InlineError, Modal, SelectInput, TextArea, TextInput } from '../../components/ui';
import { frequencyLabel, humanize, PRIORITIES, todayIn } from '../../utils/format';
import { ChecklistEditor } from '../inspections/ChecklistEditor';
import { useCurrentUser } from '../auth/AuthContext';

const FREQUENCIES: FrequencyType[] = ['DAILY', 'WEEKLY', 'MONTHLY', 'CUSTOM_DAYS'];

/** Create or edit a recurring maintenance schedule (FR-006). */
export function ScheduleFormModal({
  open,
  onClose,
  schedule,
  assetId,
}: {
  open: boolean;
  onClose: () => void;
  schedule?: Schedule;
  assetId?: string;
}) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<ScheduleInput>(() =>
    schedule
      ? {
          assetId: schedule.assetId,
          name: schedule.name,
          description: schedule.description ?? '',
          workType: schedule.workType,
          priority: schedule.priority,
          frequencyType: schedule.frequencyType,
          intervalValue: schedule.intervalValue,
          startDate: schedule.startDate,
          checklistItems: schedule.checklistItems,
          defaultAssigneeId: schedule.defaultAssigneeId,
        }
      : {
          assetId: assetId ?? '',
          name: '',
          description: '',
          workType: 'PREVENTIVE_MAINTENANCE',
          priority: 'MEDIUM',
          frequencyType: 'MONTHLY',
          intervalValue: 1,
          startDate: todayIn(user.organisationTimezone),
          checklistItems: [],
        },
  );
  const assets = useQuery({
    queryKey: ['assets', 'picker'],
    queryFn: () => assetApi.list({ status: 'ACTIVE', size: 100 }),
    enabled: !assetId && !schedule,
  });
  const selectedAsset = useQuery({
    queryKey: ['asset', form.assetId],
    queryFn: () => assetApi.get(form.assetId),
    enabled: !!form.assetId,
  });
  const technicians = useTechnicians(selectedAsset.data?.locationId, user.role !== 'VIEWER');

  const mutation = useMutation({
    mutationFn: (input: ScheduleInput) => (schedule ? scheduleApi.update(schedule.id, input) : scheduleApi.create(input)),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['schedules'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      void queryClient.invalidateQueries({ queryKey: ['asset-history'] });
      onClose();
    },
  });
  const fieldErrors = mutation.error instanceof ApiError ? mutation.error.fieldErrors() : {};
  const set = <K extends keyof ScheduleInput>(k: K, v: ScheduleInput[K]) => setForm((f) => ({ ...f, [k]: v }));
  const isInspection = form.workType === 'INSPECTION';
  const checklistValid = !isInspection || form.checklistItems.some((i) => i.description.trim());

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    mutation.mutate({
      ...form,
      name: form.name.trim(),
      description: form.description?.trim() || undefined,
      defaultAssigneeId: form.defaultAssigneeId || undefined,
      checklistItems: isInspection ? form.checklistItems.filter((i: ChecklistInput) => i.description.trim()) : [],
    });
  }

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={schedule ? 'Edit schedule' : 'New maintenance schedule'}
      wide
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            type="submit"
            form="schedule-form"
            variant="primary"
            loading={mutation.isPending}
            disabled={!form.assetId || !form.name.trim() || !form.startDate || !checklistValid}
          >
            {schedule ? 'Save changes' : 'Create schedule'}
          </Button>
        </>
      }
    >
      <form id="schedule-form" onSubmit={onSubmit} noValidate className="form-stack">
        {!assetId && !schedule && (
          <SelectInput
            label="Asset"
            required
            value={form.assetId}
            onChange={(e) => set('assetId', e.target.value)}
            placeholder={assets.isLoading ? 'Loading assets…' : 'Select an active asset'}
            options={(assets.data?.items ?? []).map((a) => ({ value: a.id, label: `${a.assetCode} — ${a.name} (${a.locationName ?? ''})` }))}
            error={fieldErrors.assetId}
          />
        )}
        <div className="form-row">
          <TextInput label="Schedule name" required value={form.name} onChange={(e) => set('name', e.target.value)} placeholder="e.g. Monthly generator service" maxLength={150} error={fieldErrors.name} />
          <SelectInput
            label="Work type"
            value={form.workType}
            onChange={(e) => set('workType', e.target.value as ScheduleInput['workType'])}
            options={[
              { value: 'PREVENTIVE_MAINTENANCE', label: 'Preventive maintenance' },
              { value: 'INSPECTION', label: 'Inspection (with checklist)' },
            ]}
          />
        </div>
        <div className="form-row form-row-3">
          <SelectInput
            label="Frequency"
            value={form.frequencyType}
            onChange={(e) => set('frequencyType', e.target.value as FrequencyType)}
            options={FREQUENCIES.map((f) => ({ value: f, label: f === 'CUSTOM_DAYS' ? 'Custom number of days' : humanize(f) }))}
          />
          <TextInput
            label={form.frequencyType === 'WEEKLY' ? 'Every N weeks' : form.frequencyType === 'MONTHLY' ? 'Every N months' : 'Every N days'}
            type="number"
            min={1}
            max={3650}
            value={form.intervalValue}
            onChange={(e) => set('intervalValue', Math.max(1, Number(e.target.value) || 1))}
            hint={frequencyLabel(form.frequencyType, form.intervalValue)}
          />
          <TextInput label="First due date" type="date" required value={form.startDate} onChange={(e) => set('startDate', e.target.value)} error={fieldErrors.startDate} />
        </div>
        <div className="form-row">
          <SelectInput label="Priority of generated work" value={form.priority} onChange={(e) => set('priority', e.target.value as ScheduleInput['priority'])} options={PRIORITIES.map((p) => ({ value: p, label: humanize(p) }))} />
          <SelectInput
            label="Assign generated work to"
            value={form.defaultAssigneeId ?? ''}
            onChange={(e) => set('defaultAssigneeId', e.target.value || undefined)}
            placeholder="Leave unassigned"
            options={(technicians.data ?? []).map((t) => ({ value: t.id, label: t.fullName }))}
            hint="Optional. Must be a technician at the asset's location."
          />
        </div>
        <TextArea label="Work instructions" value={form.description ?? ''} onChange={(e) => set('description', e.target.value)} maxLength={5000} />
        {isInspection && (
          <ChecklistEditor items={form.checklistItems} onChange={(items) => set('checklistItems', items)} />
        )}
        <p className="hint">
          A work order is created automatically when each occurrence becomes due. If earlier work for this schedule is still
          outstanding, it stays visible as overdue and no duplicate is created.
        </p>
        <InlineError error={mutation.error} />
      </form>
    </Modal>
  );
}
