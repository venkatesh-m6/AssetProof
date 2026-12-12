import { Link } from 'react-router-dom';
import type { AuditEntry } from '../../types/api';
import { describeAction, formatDateTime, humanize } from '../../utils/format';

function summarise(entry: AuditEntry): string[] {
  const s = entry.changeSummary ?? {};
  const lines: string[] = [];
  const str = (v: unknown) => (v === null || v === undefined ? '—' : String(v));
  if (typeof s.workOrderNumber === 'number' || typeof s.workOrderNumber === 'string') lines.push(`WO-${s.workOrderNumber}`);
  if (s.reason) lines.push(`Reason: ${str(s.reason)}`);
  if (s.comments) lines.push(`Comments: ${str(s.comments)}`);
  if (s.completionNotes) lines.push(`Notes: ${str(s.completionNotes)}`);
  if (s.note) lines.push(`“${str(s.note)}”`);
  if (s.inspectionOutcome) lines.push(`Inspection ${str(s.inspectionOutcome).toLowerCase()}`);
  if (s.occurrenceDate) lines.push(`Occurrence ${str(s.occurrenceDate)}`);
  if (Array.isArray(s.results)) {
    for (const r of s.results as Record<string, unknown>[]) {
      lines.push(`${str(r.item)}: ${humanize(str(r.result))}${r.notes ? ` — ${str(r.notes)}` : ''}`);
    }
  }
  if (!lines.length) {
    for (const [key, value] of Object.entries(s)) {
      if (value && typeof value === 'object' && !Array.isArray(value) && 'to' in (value as object)) {
        const v = value as { from: unknown; to: unknown };
        lines.push(`${humanize(key)}: ${str(v.from)} → ${str(v.to)}`);
      } else if (key === 'from' || key === 'to') {
        continue;
      }
    }
    if ('from' in s && 'to' in s && typeof s.from === 'string') lines.push(`${humanize(str(s.from))} → ${humanize(str(s.to))}`);
  }
  return lines.slice(0, 8);
}

/** Timeline of audit entries for an asset or work order (FR-017). */
export function HistoryList({ entries, linkWorkOrders = true }: { entries: AuditEntry[]; linkWorkOrders?: boolean }) {
  return (
    <ol className="timeline">
      {entries.map((e) => {
        const lines = summarise(e);
        return (
          <li key={e.id} className={`timeline-item timeline-${e.action.includes('FAIL') || e.changeSummary?.inspectionOutcome === 'FAILED' ? 'danger' : e.channel.toLowerCase()}`}>
            <div className="timeline-head">
              <strong>
                {linkWorkOrders && e.entityType === 'WORK_ORDER' ? (
                  <Link to={`/work-orders/${e.entityId}`}>{describeAction(e.action)}</Link>
                ) : (
                  describeAction(e.action)
                )}
              </strong>
              <span className="timeline-meta">
                {e.actorName}
                {e.channel === 'MCP' && <span className="badge badge-claude">via Claude</span>}
                {' · '}
                <time dateTime={e.createdAt}>{formatDateTime(e.createdAt)}</time>
              </span>
            </div>
            {lines.length > 0 && (
              <ul className="timeline-lines">
                {lines.map((l, i) => (
                  <li key={i}>{l}</li>
                ))}
              </ul>
            )}
          </li>
        );
      })}
    </ol>
  );
}
