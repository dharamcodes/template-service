package com.example.app.traffic.rule;

import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import com.example.app.traffic.model.request.ViolationEventRequest;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Stateless Strategy evaluator for {@link RuleType#SPEED_LIMIT} (`observedSpeedKmh > maxSpeedKmh + graceKmh`). */
@Component
public class SpeedLimitRuleEvaluator implements ViolationRuleEvaluator {

    @Override
    public RuleType supportedRuleType() {
        return RuleType.SPEED_LIMIT;
    }

    @Override
    public Optional<TriggeredRuleViolation> evaluate(RuleSnapshot rule, ViolationEventRequest event) {
        if (event.observedSpeedKmh() == null || rule.maxSpeedKmh() == null) {
            return Optional.empty();
        }
        int graceKmh = rule.graceKmh() == null ? 0 : rule.graceKmh();
        int thresholdKmh = rule.maxSpeedKmh() + graceKmh;
        if (event.observedSpeedKmh() <= thresholdKmh) {
            return Optional.empty();
        }
        String detail =
                "Observed speed " + event.observedSpeedKmh() + " km/h exceeds threshold " + thresholdKmh + " km/h";
        return Optional.of(
                new TriggeredRuleViolation(
                        rule.ruleCode(), rule.name(), RuleType.SPEED_LIMIT, rule.fineAmount(), detail));
    }
}
