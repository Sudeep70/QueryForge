package dev.queryforge.api;

import dev.queryforge.domain.ComparisonResult;
import dev.queryforge.domain.QueryChallenge;
import dev.queryforge.service.ChallengeCatalog;
import dev.queryforge.service.QueryMeasurementService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/challenges")
public class ChallengeController {
    private final ChallengeCatalog catalog;
    private final QueryMeasurementService measurementService;

    public ChallengeController(ChallengeCatalog catalog, QueryMeasurementService measurementService) {
        this.catalog = catalog;
        this.measurementService = measurementService;
    }

    @GetMapping
    public List<QueryChallenge> listChallenges() {
        return catalog.findAll();
    }

    @GetMapping("/{id}")
    public QueryChallenge getChallenge(@PathVariable String id) {
        return catalog.getRequired(id);
    }

    @PostMapping("/{id}/compare")
    public ComparisonResult compare(@PathVariable String id) {
        return measurementService.compare(id);
    }
}
