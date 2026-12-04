package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Service.LaunchGate;

/** Public: whether FeatureMe is open yet, and when it opens (the countdown on the website and app) */
@RestController
@RequestMapping("/api/launch")
public class LaunchController {

    private final LaunchGate gate;

    public LaunchController(LaunchGate gate) {
        this.gate = gate;
    }

    @GetMapping
    public Map<String, Object> status() {
        Instant now = Instant.now();
        Map<String, Object> result = new HashMap<>();
        result.put("open", gate.isOpen(now));
        result.put("launchAt", gate.launchAt() == null ? null : gate.launchAt().toString());
        result.put("now", now.toString()); // so the countdown doesn't depend on the device's clock
        result.put("message", gate.message());
        return result;
    }
}
