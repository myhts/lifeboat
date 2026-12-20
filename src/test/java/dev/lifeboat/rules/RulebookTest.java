package dev.lifeboat.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class RulebookTest {

    @Test
    void loadsTheWaitAtHomeLineFromTheRulebookFile() {
        Rulebook rulebook = Rulebook.load("/rules/rulebook.yaml");

        assertThat(rulebook.waitAtHomeBelow()).isEqualTo(Duration.ofHours(6));
    }

    @Test
    void readsAnotherNumberFromYamlAndRefusesBadValues() {
        assertThat(Rulebook.fromYaml("waitAtHomeBelowHours: 4.5").waitAtHomeBelow())
                .isEqualTo(Duration.ofMinutes(270));
        assertThatThrownBy(() -> Rulebook.fromYaml("waitAtHomeBelowHours: -1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Rulebook.fromYaml("other: 1"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
