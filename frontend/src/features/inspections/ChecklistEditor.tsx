import { Button } from '../../components/ui';
import type { ChecklistInput } from '../../services/api';

/** Edits a list of checklist items (inspection templates and new inspection work orders). */
export function ChecklistEditor({ items, onChange }: { items: ChecklistInput[]; onChange: (items: ChecklistInput[]) => void }) {
  const update = (index: number, patch: Partial<ChecklistInput>) =>
    onChange(items.map((item, i) => (i === index ? { ...item, ...patch } : item)));
  return (
    <fieldset className="checklist-editor">
      <legend>
        Inspection checklist <span className="required">*</span>
      </legend>
      {items.length === 0 && <p className="hint">Add at least one item for the technician to check.</p>}
      {items.map((item, index) => (
        <div className="checklist-editor-row" key={index}>
          <span className="checklist-number">{index + 1}.</span>
          <input
            aria-label={`Checklist item ${index + 1}`}
            value={item.description}
            maxLength={250}
            placeholder="e.g. Emergency stop button works"
            onChange={(e) => update(index, { description: e.target.value })}
          />
          <label className="checkbox">
            <input type="checkbox" checked={item.required} onChange={(e) => update(index, { required: e.target.checked })} />
            Required
          </label>
          <Button size="sm" variant="ghost" aria-label={`Remove item ${index + 1}`} onClick={() => onChange(items.filter((_, i) => i !== index))}>
            Remove
          </Button>
        </div>
      ))}
      <Button size="sm" onClick={() => onChange([...items, { description: '', required: true }])}>
        + Add checklist item
      </Button>
    </fieldset>
  );
}
