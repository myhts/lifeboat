package dev.lifeboat.rules;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Sample rules, editable without code; not real law. */
public record Rulebook(Duration waitAtHomeBelow) {

    public Rulebook {
        if (waitAtHomeBelow == null || waitAtHomeBelow.isNegative()) {
            throw new IllegalArgumentException("waitAtHomeBelow must not be negative");
        }
    }

    public static Rulebook load(String resource) {
        try (InputStream in = Rulebook.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("no rulebook resource " + resource);
            }
            return fromYaml(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Rulebook fromYaml(String yaml) {
        Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(yaml);
        if (!(loaded instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("rulebook must be a YAML mapping");
        }
        Object hours = map.get("waitAtHomeBelowHours");
        if (!(hours instanceof Number number) || number.doubleValue() < 0) {
            throw new IllegalArgumentException("rulebook.waitAtHomeBelowHours must be a non-negative number");
        }
        return new Rulebook(Duration.ofMinutes(Math.round(number.doubleValue() * 60)));
    }
}
