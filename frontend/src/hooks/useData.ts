import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { assetApi, locationApi, userApi } from '../services/api';

export function useLocations() {
  return useQuery({ queryKey: ['locations'], queryFn: locationApi.list, staleTime: 60_000 });
}

export function useCategories() {
  return useQuery({ queryKey: ['asset-categories'], queryFn: assetApi.categories, staleTime: 60_000 });
}

export function useTechnicians(locationId: string | undefined, enabled = true) {
  return useQuery({
    queryKey: ['technicians', locationId],
    queryFn: () => userApi.technicians(locationId as string),
    enabled: !!locationId && enabled,
    staleTime: 30_000,
  });
}

export function useDebounced<T>(value: T, delay = 300): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const t = window.setTimeout(() => setDebounced(value), delay);
    return () => window.clearTimeout(t);
  }, [value, delay]);
  return debounced;
}
