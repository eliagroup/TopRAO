/*
 * Copyright 2026 50Hertz Transmission GmbH and Elia Transmission Belgium SA/NV
 *
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
 * If a copy of the MPL was not distributed with this file,
 * you can obtain one at https://mozilla.org/MPL/2.0/.
 * Mozilla Public License, version 2.0
 */

package com.toprao.crac;

import com.powsybl.openrao.roda.parameters.RodaParameters;
import com.toprao.toop.data.ToOpLfResult;
import com.toprao.toop.data.ToOpN1Definition;

import java.util.List;

public class TopRaoCracCreatorBuilder {
    ToOpN1Definition n1Definition;
    ToOpLfResult lfResult = null;
    RodaParameters forcedActions = null;
    CracGenerationParameters cracGenerationParameters = null;
    boolean addFictGensToNetwork = false;

    public TopRaoCracCreatorBuilder(ToOpN1Definition n1Definition) {
        this.n1Definition = n1Definition;
    }

    @SuppressWarnings("EI_EXPOSE_REP2")
    public TopRaoCracCreatorBuilder setLfResult(ToOpLfResult lfResult) {
        this.lfResult = lfResult;
        return this;
    }

    public TopRaoCracCreatorBuilder setForcedActions(RodaParameters forcedActions) {
        this.forcedActions = forcedActions;
        return this;
    }

    public TopRaoCracCreatorBuilder setCracGenerationParameters(CracGenerationParameters cracGenerationParameters) {
        this.cracGenerationParameters = cracGenerationParameters;
        return this;
    }

    public TopRaoCracCreatorBuilder setAddFictGensToNetwork(boolean addFictGensToNetwork) {
        this.addFictGensToNetwork = addFictGensToNetwork;
        return this;
    }

    public TopRaoCracCreator build() {
        if (forcedActions == null) {
            forcedActions = new RodaParameters(List.of());
        }

        if (cracGenerationParameters == null) {
            cracGenerationParameters = new CracGenerationParameters();
        }

        return new TopRaoCracCreator(cracGenerationParameters, n1Definition, lfResult, forcedActions, addFictGensToNetwork);
    }
}
