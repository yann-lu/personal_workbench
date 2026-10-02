import axios, { AxiosError } from 'axios'
import type { ApiEnvelope } from '@/shared/types'

const TOKEN_KEY = 'workbench.token'

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}
export function setToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token)
}
export function clearToken(): void {
  localStorage.removeItem(TOKEN_KEY)
}

export const http = axios.create({
  baseURL: '/',
  timeout: 20000,
})

http.interceptors.request.use((config) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

type ErrorHandler = (message: string, status: number) => void
let handleError: ErrorHandler = () => {}
let handleUnauthorized: () => void = () => {}

export function bindHttpHandlers(handlers: {
  onError: ErrorHandler
  onUnauthorized: () => void
}): void {
  handleError = handlers.onError
  handleUnauthorized = handlers.onUnauthorized
}

function extractMessage(err: AxiosError): string {
  const data = err.response?.data as ApiEnvelope<unknown> | undefined
  if (data && typeof data.message === 'string' && data.message) {
    return data.message
  }
  if (err.code === 'ECONNABORTED') return '请求超时，请重试'
  if (!err.response) return '网络异常，无法连接服务器'
  return `请求失败（${err.response.status}）`
}

http.interceptors.response.use(
  (response) => {
    const body = response.data as ApiEnvelope<unknown> | unknown
    if (
      body &&
      typeof body === 'object' &&
      'code' in body &&
      (body as ApiEnvelope<unknown>).code !== 0
    ) {
      const envelope = body as ApiEnvelope<unknown>
      handleError(envelope.message || '业务错误', response.status)
      return Promise.reject(new Error(envelope.message || '业务错误'))
    }
    return response
  },
  (err: AxiosError) => {
    const status = err.response?.status ?? 0
    if (status === 401) {
      handleUnauthorized()
    } else {
      handleError(extractMessage(err), status)
    }
    return Promise.reject(err)
  },
)

export async function getData<T>(url: string, params?: Record<string, unknown>): Promise<T> {
  const res = await http.get<ApiEnvelope<T>>(url, { params })
  return res.data.data
}

export async function postData<T>(url: string, body?: unknown): Promise<T> {
  const res = await http.post<ApiEnvelope<T>>(url, body ?? {})
  return res.data.data
}

export async function putData<T>(url: string, body?: unknown): Promise<T> {
  const res = await http.put<ApiEnvelope<T>>(url, body ?? {})
  return res.data.data
}

export async function patchData<T>(url: string, body?: unknown): Promise<T> {
  const res = await http.patch<ApiEnvelope<T>>(url, body ?? {})
  return res.data.data
}

export async function deleteData<T>(url: string): Promise<T> {
  const res = await http.delete<ApiEnvelope<T>>(url)
  return res.data.data
}
