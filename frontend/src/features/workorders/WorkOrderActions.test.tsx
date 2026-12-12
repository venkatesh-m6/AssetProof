import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { WorkOrderActions } from './WorkOrderActions';
import { adminUser, mockApi, ok, renderApp, WhenSignedIn } from '../../test-utils';
import type { WorkOrderDetail } from '../../types/api';

const base: WorkOrderDetail = {
  workOrder: {
    id: 'wo1', workOrderNumber: 1001, title: 'Service generator', workType: 'PREVENTIVE_MAINTENANCE', priority: 'HIGH',
    status: 'SUBMITTED', overdue: false, dueDate: '2026-12-11', source: 'MANUAL', assetId: 'a1', locationId: 'l1',
    reopenCount: 0, createdAt: '', updatedAt: '', completionNotes: 'Oil changed',
  },
  checklist: [], notes: [], submissions: [], reviews: [], repairWorkOrders: [], timeline: [],
  allowedActions: ['REVIEW'],
};

describe('<WorkOrderActions />', () => {
  it('shows only the actions the server allows', async () => {
    mockApi((url) => (url.includes('/auth/me') ? ok(adminUser) : ok([])));
    renderApp(<WhenSignedIn><WorkOrderActions detail={base} pendingResults={[]} checklistProblems={[]} onRepairCreated={() => {}} /></WhenSignedIn>, { token: 't' });
    expect(await screen.findByRole('button', { name: 'Review submission' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Start work' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Submit/ })).not.toBeInTheDocument();
  });

  it('requires a reason before returning work for correction', async () => {
    const calls = mockApi((url) => {
      if (url.includes('/auth/me')) return ok(adminUser);
      if (url.endsWith('/work-orders/wo1/review')) return ok({ ...base.workOrder, status: 'IN_PROGRESS' });
      return ok([]);
    });
    renderApp(<WhenSignedIn><WorkOrderActions detail={base} pendingResults={[]} checklistProblems={[]} onRepairCreated={() => {}} /></WhenSignedIn>, { token: 't' });
    await userEvent.click(await screen.findByRole('button', { name: 'Review submission' }));
    await userEvent.click(screen.getByRole('radio', { name: 'Return for correction' }));
    expect(screen.getAllByRole('button', { name: 'Return for correction' }).at(-1)).toBeDisabled();
    await userEvent.type(screen.getByLabelText(/What needs to be corrected/), 'Add filter part number');
    await userEvent.click(screen.getAllByRole('button', { name: 'Return for correction' }).at(-1)!);
    expect(calls.find((c) => c.url.endsWith('/review'))?.body).toEqual({ decision: 'RETURN', comments: 'Add filter part number' });
  });

  it('blocks submission until required checklist items are complete', async () => {
    mockApi((url) => (url.includes('/auth/me') ? ok({ ...adminUser, role: 'TECHNICIAN' }) : ok([])));
    const detail: WorkOrderDetail = { ...base, workOrder: { ...base.workOrder, status: 'IN_PROGRESS' }, allowedActions: ['SUBMIT', 'HOLD', 'ADD_NOTE'] };
    renderApp(<WhenSignedIn><WorkOrderActions detail={detail} pendingResults={[]} checklistProblems={['Record a result for “Belt”']} onRepairCreated={() => {}} /></WhenSignedIn>, { token: 't' });
    await userEvent.click(await screen.findByRole('button', { name: 'Submit for review' }));
    expect(screen.getByText('Record a result for “Belt”')).toBeInTheDocument();
    await userEvent.type(screen.getByLabelText(/Completion notes/), 'Done');
    expect(screen.getByRole('button', { name: 'Submit' })).toBeDisabled();
  });
});
