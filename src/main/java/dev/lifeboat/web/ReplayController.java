package dev.lifeboat.web;

import dev.lifeboat.conductor.Conductor;
import dev.lifeboat.conductor.SnapshotState;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReplayController {

    record ReplyRequest(String text) {
    }

    /** Same limit as the reply box's maxlength, enforced here so a direct POST cannot send more. */
    static final int MAX_REPLY_LENGTH = 500;

    private final Conductor conductor;

    ReplayController(Conductor conductor) {
        this.conductor = conductor;
    }

    /** Starts a fresh run of replay 1; refused only while a run is already playing. */
    @PostMapping("/api/replay")
    ResponseEntity<Map<String, String>> start(HttpServletRequest request) {
        if (conductor.startReplay(VisitorCookieFilter.visitorId(request))) {
            return ResponseEntity.accepted().body(Map.of("status", "started"));
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("status", "already running"));
    }

    /** Queues one reply from the demo passenger; blank text is refused and so is a reply before the demo exists. */
    @PostMapping("/api/reply")
    ResponseEntity<Map<String, String>> reply(@RequestBody(required = false) ReplyRequest body,
                                              HttpServletRequest request) {
        String text = body == null ? null : body.text();
        if (text == null || text.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("status", "blank reply"));
        }
        if (text.length() > MAX_REPLY_LENGTH) {
            return ResponseEntity.badRequest().body(Map.of("status", "reply too long"));
        }
        if (!conductor.reply(text.trim(), VisitorCookieFilter.visitorId(request))) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("status", "no demo passenger yet"));
        }
        return ResponseEntity.accepted().body(Map.of("status", "queued"));
    }

    /** The one demo passenger shown on the phone view, once chosen. */
    @GetMapping("/api/demo")
    ResponseEntity<SnapshotState.Demo> demo() {
        return conductor.demo().map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
