import { useState } from 'react';
import { Link } from 'react-router-dom';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { auditApi } from '../services/api';
import { Badge, Card, EmptyState, ErrorState, Loading, PageHeader, Pagination } from '../components/ui';
import { describeAction, formatDateTime, humanize } from '../utils/format';

const ENTITY_LINKS: Record<string, (id: string) => string> = {
  ASSET: (id) => `/assets/${id}`,
  WORK_ORDER: (id) => `/work-orders/${id}`,
};

/** Audit history (SRS 12.2): actor, action, entity, timestamp, change summary. Admin only. */
export function AuditPage() {
  const [entityType, setEntityType] = useState('');
  const [channel, setChannel] = useState('');
  const [page, setPage] = useState(0);
  const [expanded, setExpanded] = useState<string | null>(null);
  const query = useQuery({
    queryKey: ['audit', { entityType, channel, page }],
    queryFn: () => auditApi.list({ entityType: entityType || undefined, channel: channel || undefined, page, size: 30 }),
    placeholderData: keepPreviousData,
  });
  return (
    <>
      <PageHeader title="Audit history" subtitle="Append-only record of important actions. Entries cannot be edited." />
      <Card>
        <div className="filters">
          <select aria-label="Entity" value={entityType} onChange={(e) => { setEntityType(e.target.value); setPage(0); }}>
            <option value="">All records</option>
            {['ORGANISATION', 'LOCATION', 'USER', 'ASSET', 'SCHEDULE', 'WORK_ORDER'].map((t) => (
              <option key={t} value={t}>
                {humanize(t)}
              </option>
            ))}
          </select>
          <select aria-label="Channel" value={channel} onChange={(e) => { setChannel(e.target.value); setPage(0); }}>
            <option value="">All channels</option>
            <option value="WEB">Web dashboard</option>
            <option value="MCP">Claude (MCP)</option>
            <option value="SYSTEM">System scheduler</option>
          </select>
        </div>
        {query.isLoading ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} onRetry={() => void query.refetch()} />
        ) : query.data && query.data.items.length > 0 ? (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead>
                  <tr>
                    <th scope="col">When</th>
                    <th scope="col">Actor</th>
                    <th scope="col">Action</th>
                    <th scope="col">Entity</th>
                    <th scope="col">Changes</th>
                  </tr>
                </thead>
                <tbody>
                  {query.data.items.map((e) => {
                    const link = ENTITY_LINKS[e.entityType]?.(e.entityId);
                    const summary = JSON.stringify(e.changeSummary);
                    return (
                      <tr key={e.id}>
                        <td className="nowrap">{formatDateTime(e.createdAt)}</td>
                        <td>
                          {e.actorName}
                          {e.channel === 'MCP' && <> <Badge tone="claude">via Claude</Badge></>}
                          {e.channel === 'SYSTEM' && <> <Badge tone="muted">system</Badge></>}
                        </td>
                        <td>{describeAction(e.action)}</td>
                        <td>{link ? <Link to={link} className="primary-link">{humanize(e.entityType)}</Link> : humanize(e.entityType)}</td>
                        <td className="audit-summary">
                          {summary === '{}' ? (
                            <span className="muted">—</span>
                          ) : (
                            <button type="button" className="link-button" onClick={() => setExpanded(expanded === e.id ? null : e.id)} aria-expanded={expanded === e.id}>
                              {expanded === e.id ? 'Hide' : 'Show'} details
                            </button>
                          )}
                          {expanded === e.id && <pre>{JSON.stringify(e.changeSummary, null, 2)}</pre>}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
            <Pagination page={query.data.page} totalPages={query.data.totalPages} totalItems={query.data.totalItems} onChange={setPage} />
          </>
        ) : (
          <EmptyState title="No audit records match" />
        )}
      </Card>
    </>
  );
}
