import type { ApiError, ComparisonResult, QueryChallenge } from './types'

export async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(path, {
      ...init,
      headers: {
        Accept: 'application/json',
        ...(init?.headers ?? {}),
      },
    })
  } catch {
    throw new Error('Cannot reach QueryForge API. Start the Docker Compose stack and retry.')
  }

  if (!response.ok) {
    let body: ApiError = {}
    try {
      body = (await response.json()) as ApiError
    } catch {
      // A proxy or startup failure can return a non-JSON response.
    }
    if (response.status === 409 || body.code === 'BENCHMARK_BUSY') {
      throw new Error('Another benchmark is running. Give it a moment, then retry.')
    }
    throw new Error(body.message ?? `Request failed (${response.status}). Check the API and retry.`)
  }

  return (await response.json()) as T
}

export function getChallenges(): Promise<QueryChallenge[]> {
  return request<QueryChallenge[]>('/api/challenges')
}

export function compareChallenge(id: string): Promise<ComparisonResult> {
  return request<ComparisonResult>(`/api/challenges/${encodeURIComponent(id)}/compare`, {
    method: 'POST',
  })
}
