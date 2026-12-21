import type {
  AiTokenCreated,
  ApiEnvelope,
  IssueDetail,
  LoginResult,
  RecordIssueInput,
  RecordIssueResult,
  SearchIssuesParams,
  SearchRequirementsParams,
  RecordRequirementInput,
  RecordRequirementResult,
  UpdateRequirementInput,
  RequirementDetail,
  ProjectPick,
  UpdateIssueInput,
} from './types.js'

export type WorkbenchClientOptions = {
  baseUrl: string
  token: string
  fetchImpl?: typeof fetch
}

export class WorkbenchClient {
  private readonly baseUrl: string
  private readonly token: string
  private readonly fetchImpl: typeof fetch

  constructor(options: WorkbenchClientOptions) {
    this.baseUrl = options.baseUrl.replace(/\/$/, '')
    this.token = options.token
    this.fetchImpl = options.fetchImpl ?? fetch
  }

  static async login(baseUrl: string, username: string, password: string,
      fetchImpl?: typeof fetch): Promise<LoginResult> {
    const res = await (fetchImpl ?? fetch)(`${baseUrl.replace(/\/$/, '')}/api/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ username, password }),
    })
    const body = (await res.json()) as ApiEnvelope<LoginResult>
    if (!res.ok || body.code !== 0) {
      throw new Error(body.message || `登录失败（${res.status}）`)
    }
    return body.data
  }

  async recordIssue(input: RecordIssueInput): Promise<RecordIssueResult> {
    return this.post('/api/ai/issues/record', input)
  }

  async updateIssue(id: number, input: UpdateIssueInput): Promise<IssueDetail> {
    return this.post(`/api/ai/issues/${id}/update`, input)
  }

  async searchIssues(params: SearchIssuesParams = {}): Promise<IssueDetail[]> {
    const query = new URLSearchParams()
    for (const [key, value] of Object.entries(params)) {
      if (value !== undefined && value !== null && value !== '') {
        query.set(key, String(value))
      }
    }
    const suffix = query.size ? `?${query}` : ''
    return this.get(`/api/ai/issues/search${suffix}`)
  }

  async getIssue(id: number): Promise<IssueDetail> {
    return this.get(`/api/ai/issues/${id}`)
  }

  async createAiToken(name: string, scopes?: string): Promise<AiTokenCreated> {
    return this.post('/api/ai/tokens', scopes ? { name, scopes } : { name })
  }

  async listProjects(): Promise<ProjectPick[]> {
    return this.get('/api/ai/projects')
  }

  async recordRequirement(input: RecordRequirementInput): Promise<RecordRequirementResult> {
    return this.post('/api/ai/requirements/record', input)
  }

  async updateRequirement(taskId: number, input: UpdateRequirementInput): Promise<RequirementDetail> {
    return this.post(`/api/ai/requirements/${taskId}/update`, input)
  }

  async searchRequirements(params: SearchRequirementsParams = {}): Promise<RequirementDetail[]> {
    const query = new URLSearchParams()
    for (const [key, value] of Object.entries(params)) {
      if (value !== undefined && value !== null && value !== '') {
        query.set(key, String(value))
      }
    }
    const suffix = query.size ? `?${query}` : ''
    return this.get(`/api/ai/requirements/search${suffix}`)
  }

  async getRequirement(taskId: number): Promise<RequirementDetail> {
    return this.get(`/api/ai/requirements/${taskId}`)
  }

  private async get<T>(path: string): Promise<T> {
    return this.request<T>('GET', path)
  }

  private async post<T>(path: string, body?: unknown): Promise<T> {
    return this.request<T>('POST', path, body)
  }

  private async request<T>(method: string, path: string, body?: unknown): Promise<T> {
    const res = await this.fetchImpl(`${this.baseUrl}${path}`, {
      method,
      headers: {
        Authorization: `Bearer ${this.token}`,
        Accept: 'application/json',
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
    })
    const envelope = (await res.json()) as ApiEnvelope<T>
    if (!res.ok || envelope.code !== 0) {
      throw new Error(envelope.message || `请求失败（${res.status}）`)
    }
    return envelope.data
  }
}