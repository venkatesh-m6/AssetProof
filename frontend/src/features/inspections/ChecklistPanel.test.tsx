import { describe, expect, it, vi } from 'vitest';
import { useState } from 'react';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ChecklistPanel, changedResults, checklistProblems, draftFrom, type Draft } from './ChecklistPanel';
import type { ChecklistItemView } from '../../types/api';

const items: ChecklistItemView[] = [
  { id: 'a', description: 'Emergency stop works', required: true, sortOrder: 0 },
  { id: 'b', description: 'Belt alignment', required: true, sortOrder: 1 },
  { id: 'c', description: 'Paint condition', required: false, sortOrder: 2 },
];

describe('checklist rules (FR-011)', () => {
  it('reports unrecorded required items and failures without notes', () => {
    const draft: Draft = { a: { result: 'PASS', notes: '' }, b: { result: 'FAIL', notes: '' }, c: { notes: '' } };
    expect(checklistProblems(items, draft)).toEqual(['Describe the failure for “Belt alignment”']);
    expect(checklistProblems(items, draftFrom(items))).toHaveLength(2);
  });

  it('sends only changed results', () => {
    const saved = [{ ...items[0], result: 'PASS' as const }, items[1], items[2]];
    const draft: Draft = { a: { result: 'PASS', notes: '' }, b: { result: 'FAIL', notes: 'drifts' }, c: { notes: '' } };
    expect(changedResults(saved, draft)).toEqual([{ checklistItemId: 'b', result: 'FAIL', notes: 'drifts' }]);
  });
});

function Harness({ onSave }: { onSave: () => void }) {
  const [draft, setDraft] = useState<Draft>(draftFrom(items));
  return <ChecklistPanel items={items} editable draft={draft} onDraftChange={setDraft} onSave={onSave} />;
}

describe('<ChecklistPanel />', () => {
  it('records pass and fail results and asks for a failure note', async () => {
    const onSave = vi.fn();
    render(<Harness onSave={onSave} />);
    const save = screen.getByRole('button', { name: 'Save results' });
    expect(save).toBeDisabled();
    await userEvent.click(screen.getAllByRole('radio', { name: 'Fail' })[1]);
    expect(screen.getByPlaceholderText('Describe the failure (required)')).toBeInTheDocument();
    expect(save).toBeEnabled();
    await userEvent.click(save);
    expect(onSave).toHaveBeenCalled();
  });

  it('shows saved results read-only', () => {
    render(
      <ChecklistPanel
        items={[{ ...items[0], result: 'FAIL', notes: 'Button stuck', recordedByName: 'Tina', recordedAt: '2026-12-11T10:00:00Z' }]}
        editable={false}
        draft={{}}
        onDraftChange={() => {}}
      />,
    );
    expect(screen.getByText('Fail')).toBeInTheDocument();
    expect(screen.getByText('Button stuck')).toBeInTheDocument();
    expect(screen.getByText('1 failed')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save results' })).not.toBeInTheDocument();
  });
});
