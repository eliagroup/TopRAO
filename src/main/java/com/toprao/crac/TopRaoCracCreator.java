/*
 * Copyright 2026 50Hertz Transmission GmbH and Elia Transmission Belgium SA/NV
 *
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
 * If a copy of the MPL was not distributed with this file,
 * you can obtain one at https://mozilla.org/MPL/2.0/.
 * Mozilla Public License, version 2.0
 */

package com.toprao.crac;

import com.powsybl.action.Action;
import com.powsybl.contingency.ContingencyElement;
import com.powsybl.iidm.network.Bus;
import com.powsybl.iidm.network.Generator;
import com.powsybl.iidm.network.IdentifiableType;
import com.powsybl.iidm.network.Network;
import com.powsybl.iidm.network.TopologyKind;
import com.powsybl.iidm.network.VoltageLevel;
import com.powsybl.openrao.data.crac.api.Crac;
import com.powsybl.openrao.data.crac.api.CracCreationContext;
import com.powsybl.openrao.data.crac.api.Identifiable;
import com.powsybl.openrao.data.crac.api.parameters.CracCreationParameters;
import com.powsybl.openrao.data.crac.api.range.RangeType;
import com.powsybl.openrao.data.crac.api.rangeaction.InjectionRangeAction;
import com.powsybl.openrao.data.crac.api.rangeaction.InjectionRangeActionAdder;
import com.powsybl.openrao.data.crac.api.rangeaction.VariationDirection;
import com.powsybl.openrao.data.crac.io.network.NetworkCracCreator;
import com.powsybl.openrao.data.crac.io.network.parameters.CriticalElements;
import com.powsybl.openrao.data.crac.io.network.parameters.NetworkCracCreationParameters;
import com.powsybl.openrao.data.crac.io.network.parameters.PstRangeActions;
import com.powsybl.openrao.data.crac.io.network.parameters.RangeActionCosts;
import com.powsybl.openrao.roda.parameters.RodaParameters;
import com.powsybl.security.PostContingencyComputationStatus;
import com.powsybl.security.SecurityAnalysisResult;
import com.powsybl.security.results.PostContingencyResult;
import com.toprao.JsonUtils;
import com.toprao.sa.SaResultsConverter;
import com.toprao.sa.SecurityAnalysisRunner;
import com.toprao.toop.data.ToOpCnecResult;
import com.toprao.toop.data.ToOpLfResult;
import com.toprao.toop.data.ToOpN1Definition;
import lombok.AllArgsConstructor;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@AllArgsConstructor
public class TopRaoCracCreator implements CracCreator {

    private static final String PREVENTIVE = "preventive";
    private static final String OUTAGE = "outage";
    private static final String BASE_CASE_ID = "BASECASE";
    private static final Double CRITICAL_ELEMENTS_OPTIMIZED_MIN_V = null;

    @NonNull private CracGenerationParameters cracGenerationParameters;
    @NonNull private ToOpN1Definition n1Definition;
    private ToOpLfResult toOpLfResult;
    @NonNull private RodaParameters forcedActions;
    private boolean addFictGensToNetwork = true;

    public static final int SA_CPUS_COUNT = 1;

    @Override
    public Crac create(Network network) {
        log.info("Generating Crac");
        if (toOpLfResult == null) {
            toOpLfResult = runSa(network, n1Definition, forcedActions);
        }
        toOpLfResult.validateCnecResults(n1Definition);

        CracCreationParameters cracCreationParameters = getCracCreationParameters();

        CracCreationContext ccc = NetworkCracCreator.createCrac(network, cracCreationParameters);
        ccc.getCreationReport().printCreationReport();

        Crac crac = ccc.getCrac();
        Map<String, InjectionRangeAction> actionByGenerator = mapActionsByGenerator(crac);
        addForcedRedispatchActions(crac, network, actionByGenerator);

        log.info("Crac generated");
        log.info("Nb of CNECs : {}", crac.getCnecs().size());
        log.info("Nb of preventive CNECs: {}", crac.getCnecs().stream().filter(c -> c.getState().isPreventive()).count());
        log.info("Nb of curative CNECs : {}", crac.getCnecs().stream().filter(c -> !c.getState().isPreventive()).count());
        log.info("Nb of injection actions : {}", crac.getInjectionRangeActions().size());
        log.info("Nb of pst actions : {}", crac.getPstRangeActions().size());

        return crac;
    }

    private Map<String, InjectionRangeAction> mapActionsByGenerator(Crac crac) {
        return crac.getInjectionRangeActions().stream()
                .collect(Collectors.toMap(a -> a.getInjectionDistributionKeys().keySet().stream()
                                .findFirst()
                                .map(Identifiable::getId)
                                .orElse(null),
                        a -> a));
    }

    private void addForcedRedispatchActions(Crac crac, Network network, Map<String, InjectionRangeAction> actionByGenerator) {
        if (cracGenerationParameters.getRedispatchActions().isEmpty()) {
            log.info("No specific redispatch actions added (redispatch actions active: {}, redispatch actions size: {})", cracGenerationParameters.isRedispatchActionsFromNetwork(), cracGenerationParameters.getRedispatchActions().size());
            return;
        }

        cracGenerationParameters.getRedispatchActions().stream()
                .filter(a -> !a.getGeneratorDistributionKeys().isEmpty())
                .filter(a -> Double.isFinite(a.getActivationCost())
                        && Double.isFinite(a.getVariationCostUp())
                        && Double.isFinite(a.getVariationCostDown())
                        && Double.isFinite(a.getActivePowerMax())
                        && Double.isFinite(a.getActivePowerMin()))
                .forEach(a -> addRedispatchAction(a, crac, network, actionByGenerator));
    }

    private void addRedispatchAction(RedispatchAction inputAction, Crac crac, Network network, Map<String, InjectionRangeAction> actionByGenerator) {
        List<String> gensNotFound = checkGenerators(inputAction, crac, network, actionByGenerator);
        if (!gensNotFound.isEmpty()) {
            log.error("Generator(s) {} does not exist, action {} ignored", gensNotFound, inputAction.getId());
            return;
        }

        // remove the action on the gens if some were generated from network
        inputAction.getGeneratorDistributionKeys()
                .forEach((id, key) ->
                        Optional.ofNullable(actionByGenerator.get(id))
                                .ifPresent(a -> crac.removeInjectionRangeAction(a.getId())));

        var actionAdder = crac.newInjectionRangeAction()
                .withId(inputAction.getId())
                .withActivationCost(inputAction.getActivationCost())
                .withVariationCost(inputAction.getVariationCostUp(), VariationDirection.UP)
                .withVariationCost(inputAction.getVariationCostDown(), VariationDirection.DOWN)
                .newOnInstantUsageRule()
                    .withInstant(PREVENTIVE)
                    .add();

        if (addFictGensToNetwork) {
            createWithFictGens(inputAction, network, actionAdder);
        } else {
            createWithInputGens(inputAction, actionAdder);
        }

        actionAdder.add();
    }

    private static @NonNull List<String> checkGenerators(RedispatchAction inputAction, Crac crac, Network network, Map<String, InjectionRangeAction> actionByGenerator) {
        List<String> gensNotFound = new ArrayList<>();
        // Check if generators exist
        inputAction.getGeneratorDistributionKeys()
            .forEach((id, key) -> {
                Generator generator = network.getGenerator(id);
                if (generator == null) {
                    gensNotFound.add(id);
                }
            });
        return gensNotFound;
    }

    private static void createWithInputGens(RedispatchAction inputAction, InjectionRangeActionAdder actionAdder) {
        inputAction.getGeneratorDistributionKeys().forEach((genId, key) -> actionAdder.withNetworkElementAndKey(key, genId));
        actionAdder
                .newRange()
                .withMax(inputAction.getActivePowerMax())
                .withMin(inputAction.getActivePowerMin())
                .withRangeType(RangeType.ABSOLUTE)
                .add();
    }

    private void createWithFictGens(RedispatchAction inputAction, Network network, InjectionRangeActionAdder actionAdder) {
        inputAction.getGeneratorDistributionKeys().forEach((genId, key) -> {
            Generator fictGen = createFictitiousGenerator(inputAction, network, genId);
            actionAdder.withNetworkElementAndKey(key, fictGen.getId());
        });
        addActionRangeWithFictGens(actionAdder, inputAction, network);
    }

    private void addActionRangeWithFictGens(InjectionRangeActionAdder actionAdder, RedispatchAction action, Network network) {
        double pMax;
        double pMin;

        if (action.getGeneratorDistributionKeys().size() == 1) {
            // When the action is on 1 generator
            Map.Entry<String, Double> e = action.getGeneratorDistributionKeys().entrySet().iterator().next();
            String id = e.getKey();
            double key = e.getValue();

            Generator gen = network.getGenerator(id);
            double target = gen.getTargetP() / key;

            pMin = action.getActivePowerMin() - target;
            pMax = action.getActivePowerMax() - target;

            if (target > action.getActivePowerMax() || target < action.getActivePowerMin()) {
                log.warn("Target of generator {} is {}MW, outside of the limits of action {} ({} - {}). Generator's minP/maxP will be used instead.",
                        gen.getId(), target, action.getId(), action.getActivePowerMin(), action.getActivePowerMax());
                pMin = gen.getMinP() / key - target;
                pMax = gen.getMaxP() / key - target;
            }
        } else {
            // When action has multiple generators (case with 0 filtered before)
            // As an approximation, will consider that the setpoint is in the middle of the limits
            double range = action.getActivePowerMax() - action.getActivePowerMin();
            pMin = -range / 2;
            pMax = range / 2;
        }

        actionAdder
                .newRange()
                .withMax(pMax)
                .withMin(pMin)
                .withRangeType(RangeType.ABSOLUTE)
                .add();
    }

    private static Generator createFictitiousGenerator(RedispatchAction action, Network network, String genId) {
        Generator originalGen = network.getGenerator(genId);
        VoltageLevel voltageLevel = originalGen.getTerminal().getVoltageLevel();
        var fictGenAdder = voltageLevel.newGenerator()
                .setId(action.getId() + "_" + genId)
                .setName("FICT_" + originalGen.getNameOrId() + "_" + action.getId())
                .setFictitious(true)
                .setVoltageRegulatorOn(false)
                .setTargetP(0)
                .setTargetQ(0)
                .setMaxP(originalGen.getMaxP() - originalGen.getTargetP())
                .setMinP(originalGen.getMinP() - originalGen.getTargetP());

        Generator fictGen;
        if (voltageLevel.getTopologyKind().equals(TopologyKind.NODE_BREAKER)) {
            int oldGenNode = originalGen.getTerminal().getNodeBreakerView().getNode();
            int newGenNode = Arrays.stream(voltageLevel.getNodeBreakerView().getNodes()).max().orElse(0) + 1;
            fictGenAdder.setNode(newGenNode);
            fictGen = fictGenAdder.add();
            voltageLevel.getNodeBreakerView().newInternalConnection().setNode1(oldGenNode).setNode2(newGenNode).add();
        } else {
            fictGenAdder.setConnectableBus(originalGen.getTerminal().getBusBreakerView().getConnectableBus().getId());
            Bus bus = originalGen.getTerminal().getBusBreakerView().getBus();
            fictGenAdder.setBus(bus != null ? bus.getId() : null);
            fictGen = fictGenAdder.add();
        }
        return fictGen;
    }

    private CracCreationParameters getCracCreationParameters() {
        log.info("Creating Crac creation parameters");
        CracCreationParameters cracCreationParameters = new CracCreationParameters();
        cracCreationParameters.setDefaultMonitoredLineSide(CracCreationParameters.MonitoredLineSide.MONITOR_LINES_ON_BOTH_SIDES);
        NetworkCracCreationParameters parameters = new NetworkCracCreationParameters(null, List.of());
        cracCreationParameters.addExtension(NetworkCracCreationParameters.class, parameters);

        createCnecParameters(parameters);
        createRaParameters(parameters);

        log.info("Crac creation parameters generated");
        return cracCreationParameters;
    }

    private void createCnecParameters(NetworkCracCreationParameters parameters) {
        createFilteredCnecParameters(parameters);
        parameters.getCriticalElements().setThresholdDefinition(CriticalElements.ThresholdDefinition.PERM_LIMIT_MULTIPLIER);
        parameters.getCriticalElements().setLimitMultiplierPerInstant(Map.of(PREVENTIVE, cracGenerationParameters.getLimitMultiplierPreventive(), OUTAGE, cracGenerationParameters.getLimitMultiplierOutage()));
    }

    protected void createRaParameters(NetworkCracCreationParameters parameters) {
        parameters.getCountertradingRangeActions().setCountryFilter(Set.of());
        createPsts(parameters);
        createRedispatch(parameters);
    }

    private void createPsts(NetworkCracCreationParameters parameters) {
        if (cracGenerationParameters.isPstActionsFromNetwork()) {
            parameters.getPstRangeActions().setCountryFilter(cracGenerationParameters.getPstActionsCountries());
            parameters.getPstRangeActions().setPstRaPredicate((pst, state, context) -> state.isPreventive());
            parameters.getPstRangeActions().setAvailableTapRangesAtInstants(
                    Map.of(
                            PREVENTIVE, new PstRangeActions.TapRange(
                                    -cracGenerationParameters.getPstTapChangeMaxDown(),
                                    cracGenerationParameters.getPstTapChangeMaxUp(),
                                    RangeType.RELATIVE_TO_INITIAL_NETWORK))
            );
            parameters.getPstRangeActions().setRaCostsProvider((t2wt, instant) -> new RangeActionCosts(100, 15, 15));
        } else {
            parameters.getPstRangeActions().setCountryFilter(Set.of());
        }
    }

    private void createRedispatch(NetworkCracCreationParameters parameters) {
        if (cracGenerationParameters.isRedispatchActionsFromNetwork()) {
            createRedispatchActionsFromNetwork(parameters);
        } else {
            parameters.getRedispatchingRangeActions().setIncludeAllInjections(false);
            parameters.getRedispatchingRangeActions().setCountryFilter(Set.of());
        }
    }

    private void createRedispatchActionsFromNetwork(NetworkCracCreationParameters parameters) {
        parameters.getRedispatchingRangeActions().setIncludeAllInjections(true);
        parameters.getRedispatchingRangeActions().setCountryFilter(cracGenerationParameters.getRedispatchActionsCountries());

        parameters.getRedispatchingRangeActions().setRdRaPredicate((injection, instant, context) -> instant.isPreventive()
                && injection.getType() == IdentifiableType.GENERATOR
                && ((Generator) injection).getMaxP() > cracGenerationParameters.getRedispatchGeneratorRequiredMaxP()
                && ((Generator) injection).getMaxP() < Double.MAX_VALUE
                && ((Generator) injection).getMinP() > -Double.MAX_VALUE);
        parameters.getRedispatchingRangeActions().setRaCostsProvider((injection, instant) ->
                new RangeActionCosts(cracGenerationParameters.getRedispatchActivationCost(), cracGenerationParameters.getRedispatchCostUp(), cracGenerationParameters.getRedispatchCostDown()));
    }

    protected void createFilteredCnecParameters(NetworkCracCreationParameters parameters) {
        // TODO add a warning if the branch does not have limits on both sides
        List<String> monitoredBranchesIdsBaseCase = n1Definition.getMonitoredElements().stream().map(e -> e.getId()).toList();

        // TODO check that each cnec of n1 definition has a loadflow result associated
        Map<String, List<ToOpCnecResult>> selectedResultsByContingency = selectCnecs();
        List<String> selectedContingencyElementIds = selectedResultsByContingency.keySet().stream().flatMap(c -> n1Definition.getContingency(c).getElements().stream()).map(e -> e.getId()).toList();

        log.info("Contingency elements count : {}", selectedContingencyElementIds.size());
        parameters.getContingencies().setBranchFilter(b -> selectedContingencyElementIds.contains(b.getId()));

        parameters.getCriticalElements().setCountryFilter(CracGenerationParameters.ALL_COUNTRIES_SET);
        parameters.getCriticalElements().setOptimizedMinMaxV(CRITICAL_ELEMENTS_OPTIMIZED_MIN_V, null);
        parameters.getCriticalElements().setMonitoredMinMaxV(null);

        // TODO clean (e.g. selectedResultsByContingency -> key is contingency element -> use directly that in optimized predicate)
        Map<String, List<String>> cbco = new HashMap<>();
        selectedResultsByContingency.forEach((c, results) -> {
            var contingencyElements = n1Definition.getContingency(c).getElements();
            contingencyElements.forEach(ce -> results
                    .forEach(r -> cbco.computeIfAbsent(r.element(), re -> new ArrayList<>()).add(ce.getId()))
            );
        });

        log.info("CBCO count : {}", cbco.entrySet().stream().flatMap(e -> e.getValue().stream()).toList().size());
        parameters.getCriticalElements().setOptimizedMonitoredProvider((branch, contingency, context) -> {
            boolean optimized;
            if (contingency != null) {
                optimized = cbco.containsKey(branch.getId())
                        && contingency.getElements().stream().map(ContingencyElement::getId).anyMatch(id -> cbco.get(branch.getId()).contains(id));
            } else {
                optimized = monitoredBranchesIdsBaseCase.contains(branch.getId());
            }
            return new CriticalElements.OptimizedMonitored(optimized, false);
        });
    }

    private Map<String, List<ToOpCnecResult>> selectCnecs() {
        List<String> n1DefContingencyIds = n1Definition.getContingencies().stream().map(c -> c.getId()).toList();
        List<String> monitoredElements = n1Definition.getMonitoredElements().stream().map(e -> e.getId()).toList();

        Map<String, List<ToOpCnecResult>> baseCaseResults = toOpLfResult.getLfResultsForContingency(BASE_CASE_ID)
                .stream()
                .collect(Collectors.groupingBy(r -> r.element()));

        List<ToOpCnecResult> resultsOk = toOpLfResult.getResults()
                .stream()
                .filter(r -> n1DefContingencyIds.contains(r.contingency()))
                .filter(r -> monitoredElements.contains(r.element()))
                .filter(r -> isAffectedByContingency(r, baseCaseResults))
                .toList();
        return resultsOk.stream()
                .collect(Collectors.groupingBy(r -> r.contingency()));
    }

    private boolean isAffectedByContingency(ToOpCnecResult r, Map<String, List<ToOpCnecResult>> baseCaseResults) {
        List<ToOpCnecResult> elementBaseCaseResults = baseCaseResults.getOrDefault(r.element(), List.of());
        Optional<ToOpCnecResult> baseCaseRes = elementBaseCaseResults.stream()
                .filter(bcr -> bcr.side() == r.side())
                .findFirst();
        if (baseCaseRes.isEmpty()) {
            log.warn("No base case result for {}", r.element());
            return false;
        }
        return Math.abs(baseCaseRes.get().loading() - r.loading()) > cracGenerationParameters.getAffectedCnecMinLoadingDiff()
                && Math.abs(baseCaseRes.get().p() - r.p()) > cracGenerationParameters.getAffectedCnecMinActivePowerDiff();
    }

    private static ToOpLfResult runSa(Network network, ToOpN1Definition n1Definition, RodaParameters forcedActions) {
        log.info("N-1 LF results not provided, running security analysis on N-1 definition");

        String initialVariantId = network.getVariantManager().getWorkingVariantId();
        String saVariantId = "SA_run";
        network.getVariantManager().cloneVariant(initialVariantId, saVariantId, true);
        network.getVariantManager().setWorkingVariant(saVariantId);

        List<Action> networkActions = forcedActions.getForcedPreventiveActions();
        if (!networkActions.isEmpty()) {
            networkActions.forEach(na -> na.toModification().apply(network));
        }

        SecurityAnalysisResult saResult = new SecurityAnalysisRunner().run(network, n1Definition, SA_CPUS_COUNT);

        List<PostContingencyResult> nonConvergedResults = saResult.getPostContingencyResults().stream().filter(r -> r.getStatus() != PostContingencyComputationStatus.CONVERGED).toList();
        network.getVariantManager().setWorkingVariant(initialVariantId);
        network.getVariantManager().removeVariant(saVariantId);

        log.info("Security analysis run finished with {} non converged contingencies", nonConvergedResults.size());
        var ok = new SaResultsConverter().convertResults(saResult, network);
        JsonUtils.write(Path.of("sa_results.json"), ok);
        return ok;
    }
}
