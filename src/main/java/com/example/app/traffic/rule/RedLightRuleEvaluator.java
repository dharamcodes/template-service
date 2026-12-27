package com.example.app.traffic.rule;

import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.constant.SignalPhase;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import com.example.app.traffic.model.request.ViolationEventRequest;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Stateless Strategy evaluator for {@link RuleType#RED_LIGHT} (`RED` and `redElapsedMillis >= minRedDurationMillis`).
 */
@Component
public class RedLightRuleEvaluator implements ViolationRuleEvaluator {

    @Override
    public RuleType supportedRuleType() {
        return RuleType.RED_LIGHT;
    }

    @Override
    public Optional<TriggeredRuleViolation> evaluate(RuleSnapshot rule, ViolationEventRequest event) {
        if (event.signalPhase() != SignalPhase.RED
                || event.redElapsedMillis() == null
                || rule.minRedDurationMillis() == null
                || event.redElapsedMillis() < rule.minRedDurationMillis()) {
            return Optional.empty();
        }
        String detail =
                "Entered intersection on RED after "
                        + event.redElapsedMillis()
                        + " ms (minimum "
                        + rule.minRedDurationMillis()
                        + " ms)";
        return Optional.of(
                new TriggeredRuleViolation(
                        rule.ruleCode(), rule.name(), RuleType.RED_LIGHT, rule.fineAmount(), detail));
    }
}
