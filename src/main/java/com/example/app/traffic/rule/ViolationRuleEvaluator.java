package com.example.app.traffic.rule;

import com.example.app.traffic.constant.RuleType;
import com.example.app.traffic.model.cache.RuleSnapshot;
import com.example.app.traffic.model.entity.TriggeredRuleViolation;
import com.example.app.traffic.model.request.ViolationEventRequest;
import java.util.Optional;

/** Stateless Strategy port evaluating a single cached {@link RuleSnapshot} against incoming telemetry. */
public interface ViolationRuleEvaluator {

    RuleType supportedRuleType();

    Optional<TriggeredRuleViolation> evaluate(RuleSnapshot rule, ViolationEventRequest event);
}
