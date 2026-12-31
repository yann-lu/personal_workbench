export const LOCAL_ASSISTANT_ENTRY_URL = 'https://127.0.0.1:18443/assistant'
export const PUBLIC_HTTP_ASSISTANT_NOTICE =
  `当前公网 HTTP 入口无法直接连接本机排查助手，请在本机打开 ${LOCAL_ASSISTANT_ENTRY_URL} 继续排查。`

export function isPublicHttpOrigin(
  locationLike: Pick<Location, 'protocol' | 'hostname'> | null =
    typeof window === 'undefined' ? null : window.location,
): boolean {
  if (!locationLike || locationLike.protocol !== 'http:') return false
  return !['localhost', '127.0.0.1', '[::1]', '::1'].includes(locationLike.hostname)
}
