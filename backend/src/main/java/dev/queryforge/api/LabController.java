package dev.queryforge.api;

import dev.queryforge.service.LabService;
import dev.queryforge.service.ArenaScore;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/lab")
public class LabController {
    private final LabService lab;

    public LabController(LabService lab) { this.lab = lab; }

    @PostMapping("/strategies/{id}")
    public List<LabService.Strategy> strategies(@PathVariable String id) { return lab.strategies(id); }

    @GetMapping("/arena/{id}")
    public List<LabService.Option> choices(@PathVariable String id) { return lab.options(id); }

    @PostMapping("/arena/{id}/{choice:[0-3]}")
    public List<ArenaScore> submit(@PathVariable String id, @PathVariable int choice) {
        return ArenaScore.rank(lab.strategies(id), choice);
    }

    @PostMapping("/scale")
    public List<LabService.Point> scale() { return lab.scale(); }

    @GetMapping("/schema")
    public List<LabService.Table> schema() { return lab.schema(); }
}
