package de.ibikus.appa.hephaestus.modernjava.patterns.audittrail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.ibikus.appa.hephaestus.modernjava.patterns.audittrail.AuditTrail.Entry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuditTrailTest {

    private static final Instant NOON = Instant.parse("2026-12-25T12:00:00Z");

    private final AuditTrail trail = new AuditTrail(Clock.fixed(NOON, ZoneOffset.UTC));

    @BeforeEach
    void threeThingsHappen() {
        trail.record("Hans", "start", "FW-1");
        trail.record("Greta", "discount", "FW-1");
        trail.record("Hans", "complete", "FW-1");
    }

    @Test
    void itSaysWhoDidWhatAndWhen() {
        var second = trail.entries().get(1);

        assertThat(second.number()).isEqualTo(2);
        assertThat(second.at()).isEqualTo(NOON);
        assertThat(second.actor()).isEqualTo("Greta");
        assertThat(second.action()).isEqualTo("discount");
        assertThat(second.subject()).isEqualTo("FW-1");
        assertThat(AuditTrail.firstBroken(trail.entries())).isEmpty();
    }

    @Test
    void anotherNameInAnOldEntryIsNoticed() {
        var forged = new ArrayList<>(trail.entries());
        var greta = forged.get(1);
        forged.set(
                1, new Entry(2, greta.at(), "Otto", greta.action(), greta.subject(), greta.previous(), greta.hash()));

        assertThat(AuditTrail.firstBroken(forged)).hasValue(2);
    }

    @Test
    void aRecomputedEntryNoLongerFitsTheNextOne() {
        var forged = new ArrayList<>(trail.entries());
        var greta = forged.get(1);
        forged.set(1, AuditTrail.entry(2, greta.at(), "Otto", greta.action(), greta.subject(), greta.previous()));

        assertThat(AuditTrail.firstBroken(forged)).hasValue(3);
    }

    @Test
    void aRemovedOrMovedEntryIsNoticed() {
        var all = trail.entries();

        assertThat(AuditTrail.firstBroken(List.of(all.get(0), all.get(2)))).hasValue(2);
        assertThat(AuditTrail.firstBroken(List.of(all.get(1), all.get(2)))).hasValue(1);
        assertThat(AuditTrail.firstBroken(List.of(all.get(0), all.get(2), all.get(1))))
                .hasValue(2);
    }

    /** The two blind spots of the chain, and what closes them. */
    @Test
    void aCutEndAndAChainWrittenAnewShowOnlyAgainstAHashKeptElsewhere() {
        var kept = trail.head();
        var cut = trail.entries().subList(0, 2);
        var other = new AuditTrail(Clock.fixed(NOON, ZoneOffset.UTC));
        other.record("Hans", "start", "FW-1");
        other.record("Otto", "discount", "FW-1");
        other.record("Hans", "complete", "FW-1");

        assertThat(AuditTrail.firstBroken(cut)).isEmpty();
        assertThat(AuditTrail.firstBroken(other.entries())).isEmpty();

        assertThat(AuditTrail.vouchedFor(cut, kept)).isFalse();
        assertThat(AuditTrail.vouchedFor(other.entries(), kept)).isFalse();
    }

    @Test
    void theKeptHashVouchesForAGrownTrailButNotForABrokenOne() {
        var kept = trail.head();
        trail.record("Greta", "deliver", "FW-1");
        var broken = new ArrayList<>(trail.entries());
        broken.removeLast();
        broken.add(trail.entries().getFirst());

        assertThat(AuditTrail.vouchedFor(trail.entries(), kept)).isTrue();
        assertThat(AuditTrail.vouchedFor(broken, kept)).isFalse();
    }

    @Test
    void theBorderBetweenTwoFieldsCounts() {
        var one = AuditTrail.entry(1, NOON, "Hans", "elstart", "FW-1", AuditTrail.START);
        var other = AuditTrail.entry(1, NOON, "Hansel", "start", "FW-1", AuditTrail.START);

        assertThat(one.hash()).isNotEqualTo(other.hash());
    }

    @Test
    void anActionWithoutAnActorIsNotRecorded() {
        assertThatThrownBy(() -> trail.record(" ", "delete", "FW-1")).isInstanceOf(IllegalArgumentException.class);
        assertThat(trail.entries()).hasSize(3);
    }
}
