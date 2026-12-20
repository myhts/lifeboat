package dev.lifeboat.web;

import dev.lifeboat.conductor.Conductor;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReplayController {

    private final Conductor conductor;

    ReplayController(Conductor conductor) {
        this.conductor = conductor;
    }

    /** Starts a fresh run of replay 1; refused only while a run is already playing. */
    @PostMapping("/api/replay")
    ResponseEntity<Map<String, String>> start() {
        if (conductor.startReplay()) {
            return ResponseEntity.accepted().body(Map.of("status", "started"));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("status", "already running"));
    }

    /** The one demo passenger shown on the phone view, once chosen. */
    @GetMapping("/api/demo")
    ResponseEntity<Conductor.Demo> demo() {
        return conductor.demo().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
