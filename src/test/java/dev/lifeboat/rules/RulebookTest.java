package dev.lifeboat.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RulebookTest {

    @Test
    void loadsTheWaitAtHomeLineAndOwedAmountsFromTheRulebookFile() {
        Rulebook rulebook = Rulebook.load("/rules/rulebook.yaml");

        assertThat(rulebook.waitAtHomeBelow()).isEqualTo(Duration.ofHours(6));
        assertThat(rulebook.owedWhenAirlineAtFault()).isEqualTo(220);
        assertThat(rulebook.owedWhenNotAtFault()).isZero();
    }

    @Test
    void readsAnotherNumberFromYamlAndRefusesBadValues() {
        String yaml = """
                waitAtHomeBelowHours: 4.5
                owedWhenAirlineAtFault: 100
                owedWhenNotAtFault: 0
                """;
        assertThat(Rulebook.fromYaml(yaml).waitAtHomeBelow()).isEqualTo(Duration.ofMinutes(270));
        assertThatThrownBy(() -> Rulebook.fromYaml("waitAtHomeBelowHours: -1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rulebook.fromYaml("other: 1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rulebook.fromYaml(
                "waitAtHomeBelowHours: 6\nowedWhenAirlineAtFault: -1\nowedWhenNotAtFault: 0"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
