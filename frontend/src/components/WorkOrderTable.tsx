import { Link } from 'react-router-dom';
import type { WorkOrder } from '../types/api';
import { formatDate, WORK_TYPE_LABELS, workOrderNumber } from '../utils/format';
import { OverdueBadge, PriorityBadge, StatusBadge } from './ui';

/** Work-order list (SRS 12.2 Work-Order List): number, asset, type, technician, priority, due date, status. */
export function WorkOrderTable({ items, compact = false, showLocation = true }: { items: WorkOrder[]; compact?: boolean; showLocation?: boolean }) {
  return (
    <div className="table-wrap">
      <table className="table">
        <thead>
          <tr>
            <th scope="col">Work order</th>
            <th scope="col">Asset</th>
            {!compact && <th scope="col">Type</th>}
            {!compact && showLocation && <th scope="col">Location</th>}
            {!compact && <th scope="col">Technician</th>}
            <th scope="col">Priority</th>
            <th scope="col">Due</th>
            <th scope="col">Status</th>
          </tr>
        </thead>
        <tbody>
          {items.map((wo) => (
            <tr key={wo.id} className={wo.overdue ? 'row-overdue' : undefined}>
              <td>
                <Link to={`/work-orders/${wo.id}`} className="primary-link">
                  {workOrderNumber(wo.workOrderNumber)}
                </Link>
                <div className="cell-sub">{wo.title}</div>
              </td>
              <td>
                <span className="mono">{wo.assetCode}</span>
                <div className="cell-sub">{wo.assetName}</div>
              </td>
              {!compact && <td>{WORK_TYPE_LABELS[wo.workType]}</td>}
              {!compact && showLocation && <td>{wo.locationName}</td>}
              {!compact && <td>{wo.assignedToName ?? <span className="muted">Unassigned</span>}</td>}
              <td>
                <PriorityBadge priority={wo.priority} />
              </td>
              <td className="nowrap">{formatDate(wo.dueDate)}</td>
              <td>
                <div className="badge-stack">
                  <StatusBadge status={wo.status} />
                  {wo.overdue && <OverdueBadge />}
                </div>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
