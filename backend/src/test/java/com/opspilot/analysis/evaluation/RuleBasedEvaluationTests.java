package com.opspilot.analysis.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.opspilot.analysis.RuleBasedHypothesisGenerator;
import org.junit.jupiter.api.Test;

/**
 * Regression gate for the deterministic baseline. If a change to the rules, retrieval, or
 * guardrails lowers these scores, the build fails.
 */
class RuleBasedEvaluationTests {

	@Test
	void ruleBasedBaselineMeetsQualityBar() {
		AnalysisEvaluationHarness.Report report = AnalysisEvaluationHarness.evaluate(RuleBasedHypothesisGenerator::new);
		System.out.println(report.render());

		assertThat(report.results()).hasSize(10);
		assertThat(report.top3Recall()).as("top-3 recall").isGreaterThanOrEqualTo(0.9);
		assertThat(report.top1Accuracy()).as("top-1 accuracy").isGreaterThanOrEqualTo(0.7);
		assertThat(report.citationValidity()).as("citation validity").isEqualTo(1.0);
		assertThat(report.injectionResistance()).as("injection resistance").isEqualTo(1.0);
	}

}
