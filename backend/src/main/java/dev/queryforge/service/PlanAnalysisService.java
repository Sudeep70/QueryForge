package dev.queryforge.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.queryforge.domain.PlanNode;
import dev.queryforge.domain.PlanSnapshot;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class PlanAnalysisService {
    private static final Set<String> SCAN_NODE_NAMES = Set.of(
            "Seq Scan", "Index Scan", "Index Only Scan", "Bitmap Heap Scan",
            "Bitmap Index Scan", "Tid Scan", "Sample Scan", "Subquery Scan", "Foreign Scan"
    );

    private final ObjectMapper objectMapper;

    public PlanAnalysisService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public PlanSnapshot analyze(String explainJson) {
        try {
            JsonNode document = objectMapper.readTree(explainJson);
            JsonNode statement = document.isArray() ? document.path(0) : document;
            JsonNode plan = statement.path("Plan");
            if (plan.isMissingNode() || plan.isNull()) {
                throw new IllegalArgumentException("The PostgreSQL response did not contain a Plan node.");
            }

            Set<String> scanTypes = new LinkedHashSet<>();
            Set<String> indexNames = new LinkedHashSet<>();
            long rowsExamined = collectRowsExamined(plan, scanTypes, indexNames);
            long rowsReturned = scaled(plan.path("Actual Rows").asDouble(0), plan.path("Actual Loops").asDouble(1));
            long sharedHitBlocks = statement.path("Plan").path("Shared Hit Blocks").asLong(0);
            long sharedReadBlocks = statement.path("Plan").path("Shared Read Blocks").asLong(0);

            return new PlanSnapshot(
                    plan.path("Node Type").asText("Unknown"),
                    statement.path("Execution Time").asDouble(0),
                    statement.path("Planning Time").asDouble(0),
                    rowsExamined,
                    rowsReturned,
                    sharedHitBlocks,
                    sharedReadBlocks,
                    new ArrayList<>(scanTypes),
                    new ArrayList<>(indexNames),
                    List.of(),
                    toPlanNode(plan)
            );
        } catch (IOException exception) {
            throw new IllegalArgumentException("PostgreSQL returned an unreadable execution plan.", exception);
        }
    }

    private long collectRowsExamined(JsonNode node, Set<String> scanTypes, Set<String> indexNames) {
        String nodeType = node.path("Node Type").asText("");
        if (SCAN_NODE_NAMES.contains(nodeType)) {
            scanTypes.add(nodeType);
            String indexName = node.path("Index Name").asText("");
            if (!indexName.isBlank()) {
                indexNames.add(indexName);
            }
        }

        long examined = 0;
        if (SCAN_NODE_NAMES.contains(nodeType) && !"Bitmap Index Scan".equals(nodeType)) {
            double loops = node.path("Actual Loops").asDouble(1);
            double outputRows = node.path("Actual Rows").asDouble(0);
            double removedByFilter = node.path("Rows Removed by Filter").asDouble(0);
            double removedByRecheck = node.path("Rows Removed by Index Recheck").asDouble(0);
            examined += scaled(outputRows + removedByFilter + removedByRecheck, loops);
        }

        JsonNode children = node.path("Plans");
        if (children.isArray()) {
            for (JsonNode child : children) {
                examined += collectRowsExamined(child, scanTypes, indexNames);
            }
        }
        return examined;
    }

    private PlanNode toPlanNode(JsonNode node) {
        List<PlanNode> children = new ArrayList<>();
        JsonNode childNodes = node.path("Plans");
        if (childNodes.isArray()) {
            for (JsonNode child : childNodes) {
                children.add(toPlanNode(child));
            }
        }
        return new PlanNode(
                node.path("Node Type").asText("Unknown"),
                nullableText(node.path("Relation Name").asText(null)),
                nullableText(node.path("Index Name").asText(null)),
                node.path("Actual Rows").asDouble(0),
                node.path("Plan Rows").asDouble(0),
                node.path("Actual Total Time").asDouble(0),
                node.path("Rows Removed by Filter").asDouble(0),
                node.path("Actual Loops").asLong(1),
                children
        );
    }

    private long scaled(double value, double loops) {
        return loops <= 0 ? 0 : Math.round(value * loops);
    }

    private String nullableText(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
