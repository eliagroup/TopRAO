/*
 * Copyright 2026 50Hertz Transmission GmbH and Elia Transmission Belgium SA/NV
 *
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
 * If a copy of the MPL was not distributed with this file,
 * you can obtain one at https://mozilla.org/MPL/2.0/.
 * Mozilla Public License, version 2.0
 */

package com.toprao.redispatch;

import com.powsybl.iidm.network.Branch;
import com.powsybl.iidm.network.Network;
import com.toprao.crac.CracGenerationParameters;
import com.toprao.toop.data.ToOpCnecResult;
import com.toprao.toop.data.ToOpContingency;
import com.toprao.toop.data.ToOpGridElement;
import com.toprao.toop.data.ToOpLfResult;
import com.toprao.toop.data.ToOpN1Definition;

import java.util.List;

public abstract class AbstractCracGenerationTest {

    Network network;
    ToOpGridElement branch1;
    ToOpContingency contingency1;
    ToOpContingency contingency2;
    ToOpN1Definition n1Definition;
    ToOpLfResult lfResult;
    CracGenerationParameters parameters;

    ToOpGridElement toGridElement(Branch<?> branch) {
        return new ToOpGridElement(branch.getId(), branch.getNameOrId(), "branch", branch.getType().name());
    }

    ToOpContingency toContingency(Branch<?> branch) {
        return new ToOpContingency("CO_" + branch.getId(), "CO " + branch.getNameOrId(), List.of(toGridElement(branch)));
    }

    ToOpCnecResult baseCaseResult(ToOpGridElement gridElement, double loading, double p) {
        return baseCaseResult(gridElement, 1, loading, p);
    }

    ToOpCnecResult baseCaseResult(ToOpGridElement gridElement, int side, double loading, double p) {
        return new ToOpCnecResult(gridElement.getId(), "BASECASE", side, loading, p);
    }

    ToOpCnecResult contingencyResult(ToOpGridElement gridElement, ToOpContingency contingency, double loading, double p) {
        return contingencyResult(gridElement, contingency, 1, loading, p);
    }

    ToOpCnecResult contingencyResult(ToOpGridElement gridElement, ToOpContingency contingency, int side, double loading, double p) {
        return new ToOpCnecResult(gridElement.getId(), contingency.getId(), side, loading, p);
    }
}
