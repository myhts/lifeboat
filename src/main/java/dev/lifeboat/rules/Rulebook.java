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

/** Sample rules, editable without code; not real law. Amounts are in pounds and are invented. */
public record Rulebook(Duration waitAtHomeBelow, int owedWhenAirlineAtFault, int owedWhenNotAtFault) {

    public Rulebook {
        if (waitAtHomeBelow == null || waitAtHomeBelow.isNegative()) {
            throw new IllegalArgumentException("waitAtHomeBelow must not be negative");
        }
        if (owedWhenAirlineAtFault < 0 || owedWhenNotAtFault < 0) {
            throw new IllegalArgumentException("owed amounts must not be negative");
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
        return new Rulebook(
                Duration.ofMinutes(Math.round(number.doubleValue() * 60)),
                owed(map, "owedWhenAirlineAtFault"),
                owed(map, "owedWhenNotAtFault"));
    }

    private static int owed(Map<?, ?> map, String key) {
        Object value = map.get(key);
        if (!(value instanceof Number number) || number.doubleValue() < 0
                || number.doubleValue() != Math.rint(number.doubleValue())) {
            throw new IllegalArgumentException("rulebook." + key + " must be a non-negative whole number");
        }
        return number.intValue();
    }
}
