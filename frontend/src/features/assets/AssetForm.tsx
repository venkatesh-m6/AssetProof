import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { assetApi, type AssetInput } from '../../services/api';
import { ApiError } from '../../services/http';
import type { Asset } from '../../types/api';
import { useCategories, useLocations } from '../../hooks/useData';
import { Button, InlineError, Modal, SelectInput, TextArea, TextInput } from '../../components/ui';
import { useCurrentUser } from '../auth/AuthContext';

const empty: AssetInput = { locationId: '', assetCode: '', name: '', category: '' };

/** Create or edit an asset (FR-005). */
export function AssetFormModal({
  open,
  onClose,
  asset,
  onSaved,
}: {
  open: boolean;
  onClose: () => void;
  asset?: Asset;
  onSaved?: (asset: Asset) => void;
}) {
  const user = useCurrentUser();
  const queryClient = useQueryClient();
  const locations = useLocations();
  const categories = useCategories();
  const [form, setForm] = useState<AssetInput>(() =>
    asset
      ? {
          locationId: asset.locationId,
          assetCode: asset.assetCode,
          name: asset.name,
          category: asset.category,
          manufacturer: asset.manufacturer ?? '',
          model: asset.model ?? '',
          serialNumber: asset.serialNumber ?? '',
          installationDate: asset.installationDate ?? '',
          purchaseDate: asset.purchaseDate ?? '',
          warrantyEndDate: asset.warrantyEndDate ?? '',
          supplier: asset.supplier ?? '',
          description: asset.description ?? '',
        }
      : { ...empty, locationId: user.role === 'ADMIN' ? '' : (user.locationIds[0] ?? '') },
  );
  const set = (k: keyof AssetInput) => (e: { target: { value: string } }) => setForm({ ...form, [k]: e.target.value });

  const mutation = useMutation({
    mutationFn: (input: AssetInput) => (asset ? assetApi.update(asset.id, input) : assetApi.create(input)),
    onSuccess: (saved) => {
      void queryClient.invalidateQueries({ queryKey: ['assets'] });
      void queryClient.invalidateQueries({ queryKey: ['asset', saved.id] });
      void queryClient.invalidateQueries({ queryKey: ['asset-categories'] });
      void queryClient.invalidateQueries({ queryKey: ['dashboard'] });
      onSaved?.(saved);
      onClose();
    },
  });
  const fieldErrors = mutation.error instanceof ApiError ? mutation.error.fieldErrors() : {};

  function onSubmit(e: FormEvent) {
    e.preventDefault();
    const clean = Object.fromEntries(
      Object.entries(form).map(([k, v]) => [k, typeof v === 'string' && v.trim() === '' ? undefined : typeof v === 'string' ? v.trim() : v]),
    ) as unknown as AssetInput;
    mutation.mutate(clean);
  }

  const activeLocations = (locations.data ?? []).filter((l) => l.status === 'ACTIVE' || l.id === form.locationId);
  const formId = asset ? 'asset-edit-form' : 'asset-create-form';

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={asset ? `Edit ${asset.assetCode}` : 'Register asset'}
      wide
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button
            type="submit"
            form={formId}
            variant="primary"
            loading={mutation.isPending}
            disabled={!form.locationId || !form.assetCode.trim() || !form.name.trim() || !form.category.trim()}
          >
            {asset ? 'Save changes' : 'Register asset'}
          </Button>
        </>
      }
    >
      <form id={formId} onSubmit={onSubmit} noValidate className="form-stack">
        <div className="form-row">
          <TextInput label="Asset name" required value={form.name} onChange={set('name')} error={fieldErrors.name} maxLength={150} placeholder="e.g. Diesel generator" />
          <TextInput label="Asset code" required value={form.assetCode} onChange={set('assetCode')} error={fieldErrors.assetCode} maxLength={80} placeholder="e.g. GEN-001" hint="Unique within your organisation" />
        </div>
        <div className="form-row">
          <SelectInput
            label="Location"
            required
            value={form.locationId}
            onChange={set('locationId')}
            error={fieldErrors.locationId}
            placeholder="Select a location"
            options={activeLocations.map((l) => ({ value: l.id, label: l.name }))}
          />
          <TextInput label="Category" required value={form.category} onChange={set('category')} error={fieldErrors.category} list="asset-categories" maxLength={100} placeholder="e.g. Power, HVAC, Fitness" />
          <datalist id="asset-categories">
            {categories.data?.map((c) => <option key={c} value={c} />)}
          </datalist>
        </div>
        <div className="form-row form-row-3">
          <TextInput label="Manufacturer" value={form.manufacturer ?? ''} onChange={set('manufacturer')} maxLength={150} />
          <TextInput label="Model" value={form.model ?? ''} onChange={set('model')} maxLength={150} />
          <TextInput label="Serial number" value={form.serialNumber ?? ''} onChange={set('serialNumber')} maxLength={150} />
        </div>
        <div className="form-row form-row-3">
          <TextInput label="Purchase date" type="date" value={form.purchaseDate ?? ''} onChange={set('purchaseDate')} />
          <TextInput label="Installation date" type="date" value={form.installationDate ?? ''} onChange={set('installationDate')} />
          <TextInput label="Warranty end date" type="date" value={form.warrantyEndDate ?? ''} onChange={set('warrantyEndDate')} />
        </div>
        <TextInput label="Supplier" value={form.supplier ?? ''} onChange={set('supplier')} maxLength={150} />
        <TextArea label="Description" value={form.description ?? ''} onChange={set('description')} maxLength={5000} />
        <InlineError error={mutation.error} />
      </form>
    </Modal>
  );
}
