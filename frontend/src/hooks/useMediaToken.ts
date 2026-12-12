import {useQuery} from '@tanstack/react-query';
import {fetchMediaToken} from '../api/resources';

/**
 * Ressourcengebundener Media-Token (12 h) für <video>-/Untertitel-URLs.
 * Bewusst ohne Refetch: ein neuer Token änderte die Player-URL und startete das Video neu.
 * Nach 6 h gilt er als veraltet — das nächste Öffnen derselben Resource holt dann einen neuen.
 */
export function useMediaToken(resourceId: number | null | undefined) {
  return useQuery({
    queryKey: ['mediaToken', resourceId],
    queryFn: () => fetchMediaToken(resourceId!),
    enabled: !!resourceId,
    staleTime: 6 * 60 * 60 * 1000,
    gcTime: 6 * 60 * 60 * 1000,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
    refetchInterval: false,
  });
}
