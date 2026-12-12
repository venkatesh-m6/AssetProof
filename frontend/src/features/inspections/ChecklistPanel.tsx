import { useEffect, useMemo, useState } from 'react';
import type { ChecklistItemView, InspectionValue } from '../../types/api';
import type { ResultInput } from '../../services/api';
import { Button } from '../../components/ui';
import { formatDateTime } from '../../utils/format';

export type Draft = Record<string, { result?: InspectionValue; notes: string }>;

const OPTIONS: { value: InspectionValue; label: string }[] = [
  { value: 'PASS', label: 'Pass' },
  { value: 'FAIL', label: 'Fail' },
  { value: 'NOT_APPLICABLE', label: 'N/A' },
];

export function draftFrom(items: ChecklistItemView[]): Draft {
  return Object.fromEntries(items.map((i) => [i.id, { result: i.result, notes: i.notes ?? '' }]));
}

/** Results that differ from what is saved, ready to send to the API. */
export function changedResults(items: ChecklistItemView[], draft: Draft): ResultInput[] {
  return items
    .filter((i) => {
      const d = draft[i.id];
      return d?.result && (d.result !== i.result || (d.notes ?? '') !== (i.notes ?? ''));
    })
    .map((i) => ({ checklistItemId: i.id, result: draft[i.id].result as InspectionValue, notes: draft[i.id].notes.trim() || undefined }));
}

export function checklistProblems(items: ChecklistItemView[], draft: Draft): string[] {
  const problems: string[] = [];
  for (const i of items) {
    const d = draft[i.id];
    if (i.required && !d?.result) problems.push(`Record a result for “${i.description}”`);
    if (d?.result === 'FAIL' && !d.notes.trim()) problems.push(`Describe the failure for “${i.description}”`);
  }
  return problems;
}

/** Inspection checklist with PASS / FAIL / N/A results (FR-011). */
export function ChecklistPanel({
  items,
  editable,
  draft,
  onDraftChange,
  onSave,
  saving,
}: {
  items: ChecklistItemView[];
  editable: boolean;
  draft: Draft;
  onDraftChange: (draft: Draft) => void;
  onSave?: () => void;
  saving?: boolean;
}) {
  const [showAll, setShowAll] = useState(true);
  useEffect(() => setShowAll(true), [items.length]);
  const dirty = useMemo(() => changedResults(items, draft).length > 0, [items, draft]);
  const failed = items.filter((i) => i.result === 'FAIL').length;
  const recorded = items.filter((i) => i.result).length;

  return (
    <div className="checklist">
      <div className="checklist-summary">
        <span>
          {recorded} of {items.length} recorded
        </span>
        {failed > 0 && <span className="badge badge-danger">{failed} failed</span>}
        {!editable && items.length > 5 && (
          <button type="button" className="link-button" onClick={() => setShowAll((s) => !s)}>
            {showAll ? 'Show failures only' : 'Show all'}
          </button>
        )}
      </div>
      <ol className="checklist-items">
        {items
          .filter((i) => showAll || i.result === 'FAIL')
          .map((item) => {
            const d = draft[item.id] ?? { notes: '' };
            const current = editable ? d.result : item.result;
            return (
              <li key={item.id} className={`checklist-item${current === 'FAIL' ? ' is-fail' : current === 'PASS' ? ' is-pass' : ''}`}>
                <div className="checklist-item-main">
                  <div>
                    <span className="checklist-text">{item.description}</span>
                    {item.required ? <span className="required-tag">Required</span> : <span className="optional-tag">Optional</span>}
                  </div>
                  {editable ? (
                    <div className="result-toggle" role="radiogroup" aria-label={`Result for ${item.description}`}>
                      {OPTIONS.map((o) => (
                        <button
                          key={o.value}
                          type="button"
                          role="radio"
                          aria-checked={d.result === o.value}
                          className={`result-${o.value.toLowerCase()}${d.result === o.value ? ' selected' : ''}`}
                          onClick={() => onDraftChange({ ...draft, [item.id]: { ...d, result: o.value } })}
                        >
                          {o.label}
                        </button>
                      ))}
                    </div>
                  ) : (
                    <span className={`result-pill result-${(item.result ?? 'none').toLowerCase()}`}>
                      {item.result ? OPTIONS.find((o) => o.value === item.result)?.label : 'Not recorded'}
                    </span>
                  )}
                </div>
                {editable ? (
                  (d.result === 'FAIL' || d.notes) && (
                    <input
                      className="checklist-notes"
                      aria-label={`Notes for ${item.description}`}
                      placeholder={d.result === 'FAIL' ? 'Describe the failure (required)' : 'Notes'}
                      value={d.notes}
                      maxLength={2000}
                      onChange={(e) => onDraftChange({ ...draft, [item.id]: { ...d, notes: e.target.value } })}
                    />
                  )
                ) : (
                  item.notes && <p className="checklist-note">{item.notes}</p>
                )}
                {item.recordedAt && (
                  <div className="cell-sub">
                    Recorded by {item.recordedByName} · {formatDateTime(item.recordedAt)}
                  </div>
                )}
              </li>
            );
          })}
      </ol>
      {editable && onSave && (
        <div className="checklist-actions">
          <Button onClick={onSave} disabled={!dirty} loading={saving}>
            Save results
          </Button>
          {dirty && <span className="hint">Unsaved changes. They are also saved when you submit.</span>}
        </div>
      )}
    </div>
  );
}
