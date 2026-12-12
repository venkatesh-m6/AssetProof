import { useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { assetApi } from '../services/api';
import { useCategories, useDebounced, useLocations } from '../hooks/useData';
import { useCurrentUser } from '../features/auth/AuthContext';
import { AssetFormModal } from '../features/assets/AssetForm';
import { AssetStatusBadge, Button, Card, EmptyState, ErrorState, Loading, PageHeader, Pagination } from '../components/ui';
import { can } from '../utils/permissions';
import type { AssetStatus } from '../types/api';

/** Asset list with search and filters (SRS 12.2 Asset List). */
export function AssetsPage() {
  const user = useCurrentUser();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const [search, setSearch] = useState(params.get('search') ?? '');
  const debounced = useDebounced(search);
  const [adding, setAdding] = useState(false);
  const locations = useLocations();
  const categories = useCategories();
  const locationId = params.get('locationId') ?? '';
  const category = params.get('category') ?? '';
  const status = (params.get('status') ?? '') as AssetStatus | '';
  const page = Number(params.get('page') ?? 0);

  const update = (key: string, value: string) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    if (key !== 'page') next.delete('page');
    setParams(next, { replace: true });
  };

  const query = useQuery({
    queryKey: ['assets', { locationId, category, status, search: debounced, page }],
    queryFn: () =>
      assetApi.list({
        locationId: locationId || undefined,
        category: category || undefined,
        status: status || undefined,
        search: debounced || undefined,
        page,
        size: 20,
      }),
    placeholderData: keepPreviousData,
  });

  const canManage = can(user, 'manageAssets');
  const filtered = !!(locationId || category || status || debounced);

  return (
    <>
      <PageHeader
        title="Assets"
        subtitle="Equipment registered across your permitted locations"
        actions={
          canManage && (
            <Button variant="primary" onClick={() => setAdding(true)}>
              + Add asset
            </Button>
          )
        }
      />
      <Card>
        <div className="filters">
          <input
            type="search"
            className="filter-search"
            placeholder="Search name, code or serial number"
            aria-label="Search assets"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              update('search', e.target.value);
            }}
          />
          <select aria-label="Location" value={locationId} onChange={(e) => update('locationId', e.target.value)}>
            <option value="">All locations</option>
            {locations.data?.map((l) => (
              <option key={l.id} value={l.id}>
                {l.name}
              </option>
            ))}
          </select>
          <select aria-label="Category" value={category} onChange={(e) => update('category', e.target.value)}>
            <option value="">All categories</option>
            {categories.data?.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </select>
          <select aria-label="Status" value={status} onChange={(e) => update('status', e.target.value)}>
            <option value="">Any status</option>
            <option value="ACTIVE">Active</option>
            <option value="DEACTIVATED">Deactivated</option>
            <option value="RETIRED">Retired</option>
          </select>
        </div>

        {query.isLoading ? (
          <Loading />
        ) : query.error ? (
          <ErrorState error={query.error} onRetry={() => void query.refetch()} />
        ) : query.data && query.data.items.length > 0 ? (
          <>
            <div className="table-wrap">
              <table className="table table-clickable">
                <thead>
                  <tr>
                    <th scope="col">Code</th>
                    <th scope="col">Name</th>
                    <th scope="col">Category</th>
                    <th scope="col">Location</th>
                    <th scope="col">Manufacturer / model</th>
                    <th scope="col">Status</th>
                  </tr>
                </thead>
                <tbody>
                  {query.data.items.map((a) => (
                    <tr key={a.id} onClick={() => navigate(`/assets/${a.id}`)}>
                      <td>
                        <Link to={`/assets/${a.id}`} className="primary-link mono" onClick={(e) => e.stopPropagation()}>
                          {a.assetCode}
                        </Link>
                      </td>
                      <td>{a.name}</td>
                      <td>{a.category}</td>
                      <td>{a.locationName}</td>
                      <td className="muted">{[a.manufacturer, a.model].filter(Boolean).join(' · ') || '—'}</td>
                      <td>
                        <AssetStatusBadge status={a.status} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={query.data.page} totalPages={query.data.totalPages} totalItems={query.data.totalItems} onChange={(p) => update('page', String(p))} />
          </>
        ) : (
          <EmptyState
            title={filtered ? 'No assets match these filters' : 'No assets yet'}
            message={filtered ? 'Try clearing the search or filters.' : canManage ? 'Register your first piece of equipment to start planning maintenance.' : 'Assets in your locations will appear here.'}
            action={
              !filtered && canManage ? (
                <Button variant="primary" onClick={() => setAdding(true)}>
                  Register an asset
                </Button>
              ) : undefined
            }
          />
        )}
      </Card>
      {adding && <AssetFormModal open onClose={() => setAdding(false)} onSaved={(a) => navigate(`/assets/${a.id}`)} />}
    </>
  );
}
