package dev.queryforge.domain;

public record IndexAdvice(Verdict verdict, String reason, boolean candidateUsed, Long readsToOffsetBuild, String alternativeSql) {
    public enum Verdict { CONSIDER, UNUSED, SLOWER, RETEST }
}
