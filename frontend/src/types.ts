export type QueryChallenge = {
  id: string
  order: number
  title: string
  category: string
  difficulty: string
  summary: string
  learningObjective: string
  whySlow: string
  indexExplanation: string
  querySql: string
  parameters: unknown[]
  tableName: string
  tableNames?: string[]
  indexName: string
  createIndexSql: string
  dropIndexSql: string
  expectedBenefit: string
}

export type PlanNode = {
  nodeType: string
  relationName: string | null
  indexName: string | null
  actualRows: number
  actualLoops: number
  estimatedRows: number
  actualTotalTimeMs: number
  rowsRemovedByFilter: number
  children: PlanNode[]
}

export type PlanSnapshot = {
  rootNodeType: string
  executionTimeMs: number
  planningTimeMs: number
  rowsExamined: number
  rowsReturned: number
  sharedHitBlocks: number
  sharedReadBlocks: number
  scanTypes: string[]
  indexNames: string[]
  sampleTimesMs: number[]
  planTree: PlanNode
}

export type ComparisonResult = {
  challenge: QueryChallenge
  before: PlanSnapshot
  after: PlanSnapshot
  changePercent: number
  interpretation: string
  measuredRunsPerPhase: number
  executionTimeReductionMs: number
  speedupRatio: number
  indexBuildTimeMs: number
  indexSizeBytes: number
  advice?: {
    verdict: "CONSIDER" | "SLOWER" | "UNUSED" | "RETEST"
    candidateUsed: boolean
    reason: string
    readsToOffsetBuild: number | null
    alternativeSql: string | null
  }
}

export type ApiError = {
  message?: string
  code?: string
}
