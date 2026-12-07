/*
 * Copyright 2026 50Hertz Transmission GmbH and Elia Transmission Belgium SA/NV
 *
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
 * If a copy of the MPL was not distributed with this file,
 * you can obtain one at https://mozilla.org/MPL/2.0/.
 * Mozilla Public License, version 2.0
 */

package com.toprao.redispatch;

import com.powsybl.iidm.network.Generator;
import com.powsybl.iidm.network.test.FourSubstationsNodeBreakerFactory;
import com.powsybl.openrao.data.crac.api.Crac;
import com.powsybl.openrao.data.crac.api.NetworkElement;
import com.toprao.crac.CracCreator;
import com.toprao.crac.CracGenerationParameters;
import com.toprao.crac.RedispatchAction;
import com.toprao.crac.TopRaoCracCreatorBuilder;
import com.toprao.toop.data.ToOpContingency;
import com.toprao.toop.data.ToOpLfResult;
import com.toprao.toop.data.ToOpN1Definition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class CracGenerationNodeBreakerTest extends AbstractCracGenerationTest {

    private CracCreator initFourSubstations(boolean fictGens) {
        network = FourSubstationsNodeBreakerFactory.create();
        parameters = new CracGenerationParameters();

        branch1 = toGridElement(network.getLine("LINE_S2S3"));

        ToOpContingency basecase = new ToOpContingency("BASECASE", null, List.of());
        contingency1 = toContingency(network.getLine("LINE_S3S4"));

        n1Definition = new ToOpN1Definition(
                List.of(branch1),
                List.of(basecase, contingency1),
                null);

        lfResult = new ToOpLfResult(List.of(
                baseCaseResult(branch1, 0.8, 40),
                contingencyResult(branch1, contingency1, 0.92, 46)));

        return new TopRaoCracCreatorBuilder(n1Definition)
                .setCracGenerationParameters(parameters)
                .setLfResult(lfResult)
                .setAddFictGensToNetwork(fictGens)
                .build();
    }

    @Test
    void fictitiousGeneratorsCreation() {
        CracCreator cracCreator = initFourSubstations(true);

        parameters.setRedispatchActions(List.of(
                new RedispatchAction("RA_1", Map.of("GH1", 1.), 20, 2, 2.1, 25, 20)));
        Crac crac = cracCreator.create(network);

        Generator g1 = network.getGenerator("GH1");
        Generator fictG1 = network.getGenerator("RA_1_GH1");

        NetworkElement genAction1 = crac.getInjectionRangeAction("RA_1").getInjectionDistributionKeys().keySet().stream().findFirst().orElseThrow();
        assertThat(genAction1.getId()).isEqualTo(fictG1.getId());

        // Fictitious gen is on the same electrical node as the initial one
        assertThat(fictG1.getTerminal().getBusView().getBus()).isNotNull();
        assertThat(fictG1.getTerminal().getBusView().getBus()).isEqualTo(g1.getTerminal().getBusView().getBus());
    }
}
