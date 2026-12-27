package com.example.app.traffic.rule;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.constant.SignalPhase;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import com.example.app.traffic.model.request.ViolationEventRequest;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ViolationRuleEvaluatorTest {

    private final SpeedLimitRuleEvaluator speedEvaluator = new SpeedLimitRuleEvaluator();
    private final RedLightRuleEvaluator redLightEvaluator = new RedLightRuleEvaluator();

    @Test
    void speedLimitEvaluator_ExactThresholdGraceAndNullBva() {
        assertThat(speedEvaluator.supportedRuleType()).isEqualTo(RuleType.SPEED_LIMIT);

        RuleSnapshot speedRule =
                new RuleSnapshot(
                        "r-1",
                        "SPEED-50",
                        "City 50",
                        RuleType.SPEED_LIMIT,
                        50,
                        5,
                        null,
                        new BigDecimal("125.00"),
                        "USD",
                        true);

        // Exact threshold maxSpeedKmh + graceKmh (55) -> clean (no violation)
        assertThat(speedEvaluator.evaluate(speedRule, event(55, null, null))).isEmpty();

        // Threshold + 1 (56) -> triggers violation
        Optional<TriggeredRuleViolation> triggered = speedEvaluator.evaluate(speedRule, event(56, null, null));
        assertThat(triggered).isPresent();
        assertThat(triggered.orElseThrow().ruleCode()).isEqualTo("SPEED-50");
        assertThat(triggered.orElseThrow().fineAmount()).isEqualByComparingTo("125.00");

        // Null graceKmh defaults to 0 (50 -> clean, 51 -> triggered)
        RuleSnapshot zeroGraceRule =
                new RuleSnapshot(
                        "r-2",
                        "SPEED-50-STRICT",
                        "Strict 50",
                        RuleType.SPEED_LIMIT,
                        50,
                        null,
                        null,
                        new BigDecimal("150.00"),
                        "USD",
                        true);
        assertThat(speedEvaluator.evaluate(zeroGraceRule, event(50, null, null))).isEmpty();
        assertThat(speedEvaluator.evaluate(zeroGraceRule, event(51, null, null))).isPresent();

        // Null observedSpeedKmh or null rule maxSpeedKmh -> safe empty
        assertThat(speedEvaluator.evaluate(speedRule, event(null, SignalPhase.RED, 800))).isEmpty();
        RuleSnapshot unconfiguredSpeed =
                new RuleSnapshot(
                        "r-3",
                        "SPEED-NULL",
                        "Null Max",
                        RuleType.SPEED_LIMIT,
                        null,
                        0,
                        null,
                        new BigDecimal("90.00"),
                        "USD",
                        true);
        assertThat(speedEvaluator.evaluate(unconfiguredSpeed, event(100, null, null))).isEmpty();
    }

    @Test
    void redLightEvaluator_ExactDurationPhaseAndNullBva() {
        assertThat(redLightEvaluator.supportedRuleType()).isEqualTo(RuleType.RED_LIGHT);

        RuleSnapshot redRule =
                new RuleSnapshot(
                        "r-10",
                        "RED-500",
                        "Intersection Red",
                        RuleType.RED_LIGHT,
                        null,
                        null,
                        500,
                        new BigDecimal("250.00"),
                        "USD",
                        true);

        // minRedDurationMillis - 1 (499 ms on RED) -> clean
        assertThat(redLightEvaluator.evaluate(redRule, event(null, SignalPhase.RED, 499))).isEmpty();

        // Exact minRedDurationMillis (500 ms on RED) -> triggers violation
        Optional<TriggeredRuleViolation> triggered =
                redLightEvaluator.evaluate(redRule, event(null, SignalPhase.RED, 500));
        assertThat(triggered).isPresent();
        assertThat(triggered.orElseThrow().ruleCode()).isEqualTo("RED-500");
        assertThat(triggered.orElseThrow().ruleType()).isEqualTo(RuleType.RED_LIGHT);

        // GREEN, YELLOW, null signalPhase, null redElapsedMillis, or null rule minRedDurationMillis -> clean
        assertThat(redLightEvaluator.evaluate(redRule, event(null, SignalPhase.GREEN, 900))).isEmpty();
        assertThat(redLightEvaluator.evaluate(redRule, event(null, SignalPhase.YELLOW, 900))).isEmpty();
        assertThat(redLightEvaluator.evaluate(redRule, event(null, null, 900))).isEmpty();
        assertThat(redLightEvaluator.evaluate(redRule, event(null, SignalPhase.RED, null))).isEmpty();

        RuleSnapshot unconfiguredRed =
                new RuleSnapshot(
                        "r-11",
                        "RED-NULL",
                        "Null Min",
                        RuleType.RED_LIGHT,
                        null,
                        null,
                        null,
                        new BigDecimal("200.00"),
                        "USD",
                        true);
        assertThat(redLightEvaluator.evaluate(unconfiguredRed, event(null, SignalPhase.RED, 1000))).isEmpty();
    }

    private static ViolationEventRequest event(
            Integer observedSpeedKmh, SignalPhase signalPhase, Integer redElapsedMillis) {
        return new ViolationEventRequest(
                "evt-1",
                "CAM-01",
                "NY-1234",
                Instant.parse("2026-12-26T12:00:00Z"),
                observedSpeedKmh,
                signalPhase,
                redElapsedMillis);
    }
}
