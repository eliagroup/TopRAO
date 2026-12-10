/*
 * Copyright 2026 50Hertz Transmission GmbH and Elia Transmission Belgium SA/NV
 *
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
 * If a copy of the MPL was not distributed with this file,
 * you can obtain one at https://mozilla.org/MPL/2.0/.
 * Mozilla Public License, version 2.0
 */

package com.toprao.redispatch;

import com.powsybl.iidm.network.Country;
import com.powsybl.iidm.network.Generator;
import com.powsybl.openrao.data.crac.api.Crac;
import com.powsybl.openrao.data.crac.api.NetworkElement;
import com.powsybl.openrao.data.crac.api.cnec.Cnec;
import com.powsybl.openrao.data.crac.api.range.RangeType;
import com.powsybl.openrao.data.crac.api.range.StandardRange;
import com.powsybl.openrao.data.crac.api.rangeaction.InjectionRangeAction;
import com.powsybl.openrao.data.crac.api.rangeaction.PstRangeAction;
import com.powsybl.openrao.data.crac.api.rangeaction.RangeAction;
import com.powsybl.openrao.data.crac.api.rangeaction.VariationDirection;
import com.toprao.crac.CracCreator;
import com.toprao.crac.CracGenerationParameters;
import com.toprao.crac.RedispatchAction;
import com.toprao.crac.TopRaoCracCreatorBuilder;
import com.toprao.toop.data.LfResultTestUtils;
import com.toprao.toop.data.ToOpContingency;
import com.toprao.toop.data.ToOpGridElement;
import com.toprao.toop.data.ToOpLfResult;
import com.toprao.toop.data.ToOpN1Definition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CracGenerationBusBreakerTest extends AbstractCracGenerationTest {

    private CracCreator initFourBus(boolean fictGens) {
        network = TestNetworkFactory.createFourBusNetwork();
        parameters = new CracGenerationParameters();
        branch1 = toGridElement(network.getLine("l14"));

        ToOpContingency baseCase = new ToOpContingency("BASECASE", null, List.of());
        contingency1 = toContingency(network.getLine("l12"));
        contingency2 = toContingency(network.getLine("l13"));

        List<ToOpGridElement> monitoredElements = List.of(branch1);
        List<ToOpContingency> contingencies = List.of(baseCase, contingency1, contingency2);

        n1Definition = new ToOpN1Definition(monitoredElements, contingencies, null);

        lfResult = new ToOpLfResult(List.of(
                baseCaseResult(branch1, 1, 0.8, 40),
                baseCaseResult(branch1, 2, 0.8, 40),
                contingencyResult(branch1, contingency1, 0.92, 46),
                contingencyResult(branch1, contingency2, 0.98, 49)));

        return new TopRaoCracCreatorBuilder(n1Definition)
                .setCracGenerationParameters(parameters)
                .setLfResult(lfResult)
                .setAddFictGensToNetwork(fictGens)
                .build();
    }

    private CracCreator initPst() {
        network = TestNetworkFactory.createWithPst();

        branch1 = toGridElement(network.getLine("L2"));
        List<ToOpGridElement> monitoredElements = List.of(branch1);

        ToOpContingency basecase = new ToOpContingency("BASECASE", null, List.of());
        contingency1 = toContingency(network.getLine("L1"));
        List<ToOpContingency> contingencies = List.of(basecase, contingency1);

        n1Definition = new ToOpN1Definition(monitoredElements, contingencies, null);

        lfResult = new ToOpLfResult(List.of(baseCaseResult(branch1, 0.8, 40),
                contingencyResult(branch1, contingency1, 0.92, 46)));

        parameters = new CracGenerationParameters();
        parameters.setRedispatchActionsFromNetwork(false);

        return new TopRaoCracCreatorBuilder(n1Definition)
                .setCracGenerationParameters(parameters)
                .setLfResult(lfResult)
                .build();
    }

    @Test
    void defaultParameters() {
        CracCreator cracCreator = initFourBus(false);
        Crac crac = cracCreator.create(network);

        // Preventive cnec is kept
        Cnec<?> basCaseCnec = crac.getCnec("l14_preventive");
        // cnec l14 + CO l12 kept: diff = 0.12 (>0.1) and p diff = 6 (>5)
        Cnec<?> outageCnec1 = crac.getCnec("l14_CO_l12_outage");
        // cnec l14 + CO l13 kept: loading diff = 0.18 (>0.1) and p diff = 9 (>5)
        Cnec<?> outageCnec2 = crac.getCnec("l14_CO_l13_outage");
        assertThat(crac.getCnecs()).containsExactlyInAnyOrder(outageCnec1, outageCnec2, basCaseCnec);

        assertThat(basCaseCnec.getNetworkElements()).hasSize(1);
        assertThat(basCaseCnec.getNetworkElements().stream().findFirst().get().getId()).isEqualTo(branch1.getId());
        assertThat(basCaseCnec.getState().getContingency()).isEmpty();

        assertThat(outageCnec1.getNetworkElements()).hasSize(1);
        assertThat(outageCnec1.getNetworkElements().stream().findFirst().get().getId()).isEqualTo(branch1.getId());
        assertThat(outageCnec1.getState().getContingency().get().getId()).isEqualTo(contingency1.getId());

        assertThat(outageCnec2.getNetworkElements()).hasSize(1);
        assertThat(outageCnec2.getNetworkElements().stream().findFirst().get().getId()).isEqualTo(branch1.getId());
        assertThat(outageCnec2.getState().getContingency().get().getId()).isEqualTo(contingency2.getId());
    }

    @Test
    void allContingencyCnecsFiltered() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setAffectedCnecMinActivePowerDiff(10);
        parameters.setAffectedCnecMinLoadingDiff(0.3);
        Crac crac = cracCreator.create(network);

        assertThat(crac.getCnecs()).containsExactlyInAnyOrder(crac.getCnec("l14_preventive"));
    }

    @Test
    void cnecFilteredByLoading() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setAffectedCnecMinActivePowerDiff(0);
        parameters.setAffectedCnecMinLoadingDiff(0.13);
        Crac crac = cracCreator.create(network);

        // cnec l14 + CO l12 filtered : p diff = 6 (>0) BUT loading diff = 0.12 (<0.13)
        assertThat(crac.getCnecs()).containsExactlyInAnyOrder(
                crac.getCnec("l14_CO_l13_outage"),
                crac.getCnec("l14_preventive"));
    }

    @Test
    void cnecFilteredByActivePower() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setAffectedCnecMinActivePowerDiff(7);
        parameters.setAffectedCnecMinLoadingDiff(0);
        Crac crac = cracCreator.create(network);
        // cnec l14 + CO l12 filtered : loading diff = 0.08 (>0) BUT p diff = 6 (<7)
        assertThat(crac.getCnecs()).containsExactlyInAnyOrder(
                crac.getCnec("l14_CO_l13_outage"),
                crac.getCnec("l14_preventive"));
    }

    @Test
    /**
     * Tests that a branch is kept in the CRAC if the loading exceeds the threshold only on one side
     */
    void keepBranchHasRequiredDiffOnOneSide() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setAffectedCnecMinActivePowerDiff(7);

        LfResultTestUtils.replaceResult(lfResult, contingencyResult(branch1, contingency2, 1, 0.8, 40));
        LfResultTestUtils.replaceResult(lfResult, contingencyResult(branch1, contingency2, 2, 0.98, 49));
        Crac crac = cracCreator.create(network);

        assertThat(crac.getCnecs()).containsExactlyInAnyOrder(
                crac.getCnec("l14_CO_l13_outage"),
                crac.getCnec("l14_preventive"));

        // swap sides
        LfResultTestUtils.replaceResult(lfResult, contingencyResult(branch1, contingency2, 1, 0.98, 49));
        LfResultTestUtils.replaceResult(lfResult, contingencyResult(branch1, contingency2, 2, 0.8, 40));
        Crac crac2 = cracCreator.create(network);
        assertThat(crac2.getCnecs()).containsExactlyInAnyOrder(
                crac2.getCnec("l14_CO_l13_outage"),
                crac2.getCnec("l14_preventive"));
    }

    @Test
    void monitoredBranchIgnoredWhenNoLimits() {
        CracCreator cracCreator = initFourBus(false);
        network.getLine("l14").getOrCreateSelectedOperationalLimitsGroup1().removeActivePowerLimits();
        network.getLine("l14").getOrCreateSelectedOperationalLimitsGroup2().removeActivePowerLimits();
        Crac crac = cracCreator.create(network);
        assertThat(crac.getCnecs()).isEmpty();
    }

    @Test
    void monitoredBranchOneSideLimitAccepted() {
        CracCreator cracCreator = initFourBus(false);
        network.getLine("l14").getOrCreateSelectedOperationalLimitsGroup1().removeActivePowerLimits();
        Crac crac = cracCreator.create(network);
        assertThat(crac.getCnecs()).hasSize(3);
    }

    @Test
    void monitoredBranchCurrentLimitsAccepted() {
        initFourBus(false);
        network.getLine("l14").getOrCreateSelectedOperationalLimitsGroup1().removeActivePowerLimits();
        network.getLine("l14").getOrCreateSelectedOperationalLimitsGroup1().newCurrentLimits().setPermanentLimit(2).add();
        CracCreator cracCreator = new TopRaoCracCreatorBuilder(n1Definition)
                .setLfResult(lfResult)
                .setCracGenerationParameters(parameters)
                .build();
        Crac crac = cracCreator.create(network);
        assertThat(crac.getCnecs()).hasSize(3);
    }

    @Test
    void generatorRemedialActions() {
        CracCreator cracCreator = initFourBus(false);
        Crac crac = cracCreator.create(network);

        RangeAction<?> actionG1 = crac.getRangeAction("RD_GEN_g1_preventive");
        RangeAction<?> actionG4 = crac.getRangeAction("RD_GEN_g4_preventive");
        assertThat(crac.getRangeActions()).containsExactlyInAnyOrder(actionG1, actionG4);

        assertThat(actionG1.getNetworkElements()).hasSize(1);
        assertThat(actionG1.getNetworkElements().stream().findFirst().get().getId()).isEqualTo("g1");
        assertThat(actionG1.getMaxAdmissibleSetpoint(30)).isEqualTo(50);
        assertThat(actionG1.getMinAdmissibleSetpoint(30)).isEqualTo(10);

        assertThat(actionG4.getNetworkElements()).hasSize(1);
        assertThat(actionG4.getNetworkElements().stream().findFirst().get().getId()).isEqualTo("g4");
        assertThat(actionG4.getMaxAdmissibleSetpoint(30)).isEqualTo(60);
        assertThat(actionG4.getMinAdmissibleSetpoint(30)).isEqualTo(20);
    }

    @Test
    void generatorRemedialActionsDeactivated() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchActionsFromNetwork(false);
        Crac crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).isEmpty();
    }

    @Test
    void generatorRemedialActionsSetPointsFixed() {
        CracCreator cracCreator = initFourBus(false);
        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("RD_GEN_g1_preventive");

        // min/max of remedial action are fixed (do not depend on previous instant setpoint)
        assertThat(actionG1.getMaxAdmissibleSetpoint(5)).isEqualTo(50);
        assertThat(actionG1.getMaxAdmissibleSetpoint(10)).isEqualTo(50);
        assertThat(actionG1.getMaxAdmissibleSetpoint(42)).isEqualTo(50);
        assertThat(actionG1.getMaxAdmissibleSetpoint(70)).isEqualTo(50);

        assertThat(actionG1.getMinAdmissibleSetpoint(5)).isEqualTo(10);
        assertThat(actionG1.getMinAdmissibleSetpoint(10)).isEqualTo(10);
        assertThat(actionG1.getMinAdmissibleSetpoint(42)).isEqualTo(10);
        assertThat(actionG1.getMinAdmissibleSetpoint(70)).isEqualTo(10);
    }

    @Test
    void generatorRemedialActionsDefaultCosts() {
        CracCreator cracCreator = initFourBus(false);
        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("RD_GEN_g1_preventive");

        assertThat(actionG1.getActivationCost()).contains(100.);
        assertThat(actionG1.getVariationCost(VariationDirection.UP)).contains(1.);
        assertThat(actionG1.getVariationCost(VariationDirection.DOWN)).contains(1.);
    }

    @Test
    void generatorRemedialActionsCosts() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchCostUp(2);
        parameters.setRedispatchCostDown(3);
        parameters.setRedispatchActivationCost(33);

        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("RD_GEN_g1_preventive");

        assertThat(actionG1.getActivationCost()).contains(33.);
        assertThat(actionG1.getVariationCost(VariationDirection.UP)).contains(2.);
        assertThat(actionG1.getVariationCost(VariationDirection.DOWN)).contains(3.);
    }

    @Test
    void generatorRemedialActionsRequestedMaxP() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchGeneratorRequiredMaxP(65);
        Crac crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).isEmpty();

        parameters.setRedispatchGeneratorRequiredMaxP(55);
        crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).hasSize(1);

        parameters.setRedispatchGeneratorRequiredMaxP(45);
        crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).hasSize(2);
    }

    @Test
    void generatorRemedialActionsCountries() {
        CracCreator cracCreator = initFourBus(false);
        // TODO add same test for psts
        parameters.setRedispatchActionsCountries(Set.of(Country.FR));
        Crac crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).hasSize(2);

        parameters.setRedispatchActionsCountries(Set.of(Country.BE));
        crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).isEmpty();
    }

    @Test
    void forcedRedispatchAction() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchActionsFromNetwork(false);
        parameters.setRedispatchActions(List.of(
                new RedispatchAction("g1", Map.of("g1", 1.), 20, 2, 3, 35, 20)));
        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("g1");

        assertThat(crac.getRangeActions()).hasSize(1); // No actions generated on other gens.

        assertThat(actionG1.getActivationCost()).contains(20.);
        assertThat(actionG1.getVariationCost(VariationDirection.UP)).contains(2.);
        assertThat(actionG1.getVariationCost(VariationDirection.DOWN)).contains(3.);

        assertThat(actionG1.getRanges()).hasSize(1);
        StandardRange standardRange = actionG1.getRanges().get(0);
        assertThat(standardRange.getUnit()).hasToString("MW");
        assertThat(standardRange.getRangeType()).isEqualTo(RangeType.ABSOLUTE);

        assertThat(standardRange.getMax()).isEqualTo(35);
        assertThat(standardRange.getMin()).isEqualTo(20);
    }

    @Test
    void forcedRedispatchActionMultiNode() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchActionsFromNetwork(false);
        parameters.setRedispatchActions(List.of(
                new RedispatchAction("action_1", Map.of("g1", 0.5, "g4", 0.5), 20, 2, 3, 35, 20)));
        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("action_1");

        assertThat(crac.getRangeActions()).hasSize(1); // No actions generated on other gens.

        assertThat(actionG1.getActivationCost()).contains(20.);
        assertThat(actionG1.getVariationCost(VariationDirection.UP)).contains(2.);
        assertThat(actionG1.getVariationCost(VariationDirection.DOWN)).contains(3.);

        assertThat(actionG1.getRanges()).hasSize(1);
        StandardRange standardRange = actionG1.getRanges().get(0);
        assertThat(standardRange.getUnit()).hasToString("MW");
        assertThat(standardRange.getRangeType()).isEqualTo(RangeType.ABSOLUTE);

        assertThat(standardRange.getMax()).isEqualTo(35);
        assertThat(standardRange.getMin()).isEqualTo(20);
    }

    @Test
    void forcedRedispatchActionNotExistingGen() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchActionsFromNetwork(false);
        parameters.setRedispatchActions(List.of(
                new RedispatchAction("g1", Map.of("g1", 1.), 20, 2, 3, 35, 20),
                new RedispatchAction("dummy", Map.of("g4", 0.5, "DUMMY_GEN", 0.5), 20, 2, 3, 35, 20)));
        Crac crac = cracCreator.create(network);

        // Only g1 generated, dummy is skipped
        assertThat(crac.getInjectionRangeAction("g1")).isNotNull();
        assertThat(crac.getRangeActions()).hasSize(1);
    }

    @Test
    void fictitiousGeneratorsCreation() {
        CracCreator cracCreator = initFourBus(true);

        parameters.setRedispatchActions(List.of(
                new RedispatchAction("action_1", Map.of("g1", 1.), 20, 2, 2, 35, 20)));
        Crac crac = cracCreator.create(network);

        Generator g1 = network.getGenerator("g1");
        Generator fictG1 = network.getGenerator("action_1_g1");

        NetworkElement genAction1 = crac.getInjectionRangeAction("action_1").getInjectionDistributionKeys().keySet().stream().findFirst().orElseThrow();
        assertThat(genAction1.getId()).isEqualTo(fictG1.getId());

        // Fictitious gen is on the same electrical node as the initial one
        assertThat(fictG1.getTerminal().getBusView().getBus()).isNotNull();
        assertThat(fictG1.getTerminal().getBusView().getBus()).isEqualTo(g1.getTerminal().getBusView().getBus());
    }

    @Test
    void forcedRedispatchActionFictGens() {
        CracCreator cracCreator = initFourBus(true);
        parameters.setRedispatchActions(List.of(
                new RedispatchAction("action_1", Map.of("g1", 1.), 20, 2, 2, 35, 20)));
        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("action_1");

        assertThat(actionG1.getRanges()).hasSize(1);
        StandardRange standardRange = actionG1.getRanges().get(0);
        assertThat(standardRange.getUnit()).hasToString("MW");
        assertThat(standardRange.getRangeType()).isEqualTo(RangeType.ABSOLUTE);

        // Range adapted from initial gen with target 30 to fict gen with target 0 (35 - 30 = 5,  20 - 30 = -10)
        assertThat(standardRange.getMax()).isEqualTo(5);
        assertThat(standardRange.getMin()).isEqualTo(-10);
    }

    @Test
    void forcedRedispatchActionMultiNodeFictGens() {
        CracCreator cracCreator = initFourBus(true);
        parameters.setRedispatchActionsFromNetwork(false);
        parameters.setRedispatchActions(List.of(
                new RedispatchAction("action_1", Map.of("g1", 0.5, "g4", 0.5), 20, 2, 3, 35, 20)));
        Crac crac = cracCreator.create(network);

        InjectionRangeAction actionG1 = crac.getInjectionRangeAction("action_1");

        assertThat(actionG1.getRanges()).hasSize(1);
        StandardRange standardRange = actionG1.getRanges().get(0);
        assertThat(standardRange.getUnit()).hasToString("MW");
        assertThat(standardRange.getRangeType()).isEqualTo(RangeType.ABSOLUTE);

        // Assumption is made that the setpoint is in the middle of the range
        assertThat(standardRange.getMax()).isEqualTo(7.5);
        assertThat(standardRange.getMin()).isEqualTo(-7.5);
    }

    @Test
    void generatedAndForcedActions() {
        CracCreator cracCreator = initFourBus(false);
        parameters.setRedispatchActions(List.of(
                new RedispatchAction("action_g1", Map.of("g1", 1.), 20, 2, 2, 35, 20)));
        Crac crac = cracCreator.create(network);

        assertThat(crac.getRangeActions()).hasSize(2);
        assertThat(crac.getInjectionRangeAction("RD_GEN_g4_preventive")).isNotNull(); // generated from network
        assertThat(crac.getInjectionRangeAction("action_g1")).isNotNull(); // forced action (the one generated from network has been removed)
    }

    @Test
    void pstRemedialActions() {
        CracCreator cracCreator = initPst();
        parameters.setRedispatchActionsFromNetwork(false);
        Crac crac = cracCreator.create(network);

        PstRangeAction actionPst1 = crac.getPstRangeAction("PST_RA_PS1_preventive");
        assertThat(crac.getRangeActions()).containsExactlyInAnyOrder(actionPst1);

        assertThat(actionPst1.getNetworkElements()).hasSize(1);
        assertThat(actionPst1.getNetworkElements().stream().findFirst().get().getId()).isEqualTo("PS1");

        assertThat(actionPst1.getMaxAdmissibleSetpoint(-4.5)).isEqualTo(5);
        assertThat(actionPst1.getMaxAdmissibleSetpoint(0)).isEqualTo(5);
        assertThat(actionPst1.getMaxAdmissibleSetpoint(3)).isEqualTo(5);

        assertThat(actionPst1.getMinAdmissibleSetpoint(-4.5)).isEqualTo(-5);
        assertThat(actionPst1.getMinAdmissibleSetpoint(0)).isEqualTo(-5);
        assertThat(actionPst1.getMinAdmissibleSetpoint(3)).isEqualTo(-5);
    }

    @Test
    void pstRemedialActionsDisabled() {
        CracCreator cracCreator = initPst();
        parameters.setPstActionsFromNetwork(false);
        Crac crac = cracCreator.create(network);
        assertThat(crac.getRangeActions()).isEmpty();
    }
    // todo test pst actions countries filter

    // todo test pst as monitored element + contingency + one of those and RA

}
