/*
 * Copyright 2026 50Hertz Transmission GmbH and Elia Transmission Belgium SA/NV
 *
 * This Source Code Form is subject to the terms of the Mozilla Public License, v. 2.0.
 * If a copy of the MPL was not distributed with this file,
 * you can obtain one at https://mozilla.org/MPL/2.0/.
 * Mozilla Public License, version 2.0
 */

package com.toprao.cli;

import com.powsybl.iidm.network.Network;
import com.powsybl.openrao.data.crac.api.Crac;
import com.powsybl.openrao.data.crac.api.Identifiable;
import com.powsybl.openrao.data.crac.api.rangeaction.InjectionRangeAction;
import com.powsybl.openrao.data.crac.api.rangeaction.VariationDirection;
import com.toprao.JsonUtils;
import com.toprao.redispatch.result.RaoSummary;
import org.apache.commons.cli.help.HelpAppendable;
import org.apache.commons.cli.help.HelpFormatter;
import org.apache.commons.cli.help.TextHelpAppendable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

public class CliTest {

    @Test
    void runRedispatchWithAllDefaults(@TempDir Path tempPath) {
        String gridPath = getClass().getResource("/redispatch/2nodes/TestCase2Nodes.xiidm").getPath();
        String n1DefinitionPath = getClass().getResource("/redispatch/2nodes/n1_definition_2nodes.json").getPath();

        String[] args = {"-g", gridPath, "-n", n1DefinitionPath, "-o", tempPath.toAbsolutePath().toString()};
        Main.runRedispatch(args);

        RaoSummary raoSummary = JsonUtils.read(tempPath.resolve("rao_summary.json"), RaoSummary.class);

        assertThat(raoSummary.isSecure()).isTrue();
        assertThat(raoSummary.getFunctionalCost()).isEqualTo(820);
        assertThat(raoSummary.getActions()).hasSize(2);
        assertThat(raoSummary.getLimitingElements()).hasSize(4);
    }

    @Test
    void runRedispatchWithAllOptionalArgs(@TempDir Path tempPath) {
        String gridPath = getClass().getResource("/redispatch/2nodes/TestCase2Nodes.xiidm").getPath();
        String n1DefinitionPath = getClass().getResource("/redispatch/2nodes/n1_definition_2nodes.json").getPath();
        String lfResultsPath = getClass().getResource("/redispatch/2nodes/branch_results.json").getPath();
        String raoParametersPath = getClass().getResource("/redispatch/2nodes/RaoParameters.json").getPath();
        String cracGenerationParametersPath = getClass().getResource("/redispatch/2nodes/crac_parameters.json").getPath();

        String s = """
                {
                    "forced-actions": {
                        "preventive-actions-list": {
                            "version" : "1.3",
                            "actions" : [ {
                                "type" : "TERMINALS_CONNECTION",
                                "id" : "open_FRANCE_BELGIUM_1",
                                "elementId" : "FRANCE_BELGIUM_1",
                                "open" : true
                            }]
                        }
                    }
                }
                """;

        String[] args = {"-g", gridPath,
            "-n", n1DefinitionPath,
            "-l", lfResultsPath,
            "-t", s,
            "-r", raoParametersPath,
            "-c", cracGenerationParametersPath,
            "-o", tempPath.resolve("results").toAbsolutePath().toString()};
        Main.runRedispatch(args);

        RaoSummary raoSummary = JsonUtils.read(tempPath.resolve("results").resolve("rao_summary.json"), RaoSummary.class);

        assertThat(raoSummary.isSecure()).isTrue();
        assertThat(raoSummary.getFunctionalCost()).isEqualTo(1440); // costs up and down are set to 2
        assertThat(raoSummary.getActions()).hasSize(2);
        assertThat(raoSummary.getLimitingElements()).hasSize(4);
    }

    @Test
    void runCracConversionWithAllDefaults(@TempDir Path tempPath) throws IOException {
        String gridPath = getClass().getResource("/redispatch/2nodes/TestCase2Nodes.xiidm").getPath();
        String n1DefinitionPath = getClass().getResource("/redispatch/2nodes/n1_definition_2nodes.json").getPath();

        String[] args = {"-g", gridPath, "-n", n1DefinitionPath, "-o", tempPath.toAbsolutePath().toString()};
        Main.generateCrac(args);

        Network network = Network.read(gridPath);

        Crac crac = Crac.read("crac.json", new FileInputStream(tempPath.resolve("crac.json").toString()), network);

        assertThat(crac.getContingencies()).hasSize(2);
        assertThat(crac.getContingency("CO_France-Belgium interconnection n°1").getElements()).hasSize(1);
        assertThat(crac.getContingency("CO_France-Belgium interconnection n°2").getElements()).hasSize(1);

        assertThat(crac.getRangeActions()).hasSize(4);
        assertThat(crac.getInjectionRangeActions()).hasSize(4);
        List<String> actionIds = crac.getInjectionRangeActions().stream().map(Identifiable::getId).toList();
        assertThat(actionIds).containsExactlyInAnyOrder(
                "RD_GEN_GENERATOR_BE_1.1_preventive",
                "RD_GEN_GENERATOR_BE_1.2_preventive",
                "RD_GEN_GENERATOR_FR_2_preventive",
                "RD_GEN_GENERATOR_FR_1_preventive");

        InjectionRangeAction action = crac.getInjectionRangeAction("RD_GEN_GENERATOR_BE_1.1_preventive");
        assertThat(action.getActivationCost().get()).isEqualTo(100);
        assertThat(action.getVariationCost(VariationDirection.DOWN).get()).isEqualTo(1);
        assertThat(action.getVariationCost(VariationDirection.UP).get()).isEqualTo(1);
    }

    @Test
    void runCracConversionWithAllOptionalArgs(@TempDir Path tempPath) throws IOException {
        String gridPath = getClass().getResource("/redispatch/2nodes/TestCase2Nodes.xiidm").getPath();
        String n1DefinitionPath = getClass().getResource("/redispatch/2nodes/n1_definition_2nodes.json").getPath();

        String lfResultsPath = getClass().getResource("/redispatch/2nodes/branch_results.json").getPath();
        String cracGenerationParametersPath = getClass().getResource("/redispatch/2nodes/crac_parameters.json").getPath();

        String[] args = {"-g", gridPath,
            "-n", n1DefinitionPath,
            "-l", lfResultsPath,
            "-c", cracGenerationParametersPath,
            "-o", tempPath.toAbsolutePath().toString()};
        Main.generateCrac(args);

        Network network = Network.read(gridPath);

        Crac crac = Crac.read("crac.json", new FileInputStream(tempPath.resolve("crac.json").toString()), network);

        assertThat(crac.getContingencies()).hasSize(2);
        assertThat(crac.getContingency("CO_France-Belgium interconnection n°1").getElements()).hasSize(1);
        assertThat(crac.getContingency("CO_France-Belgium interconnection n°2").getElements()).hasSize(1);

        assertThat(crac.getRangeActions()).hasSize(4);
        assertThat(crac.getInjectionRangeActions()).hasSize(4);
        List<String> actionIds = crac.getInjectionRangeActions().stream().map(Identifiable::getId).toList();
        assertThat(actionIds).containsExactlyInAnyOrder(
                "RD_GEN_GENERATOR_BE_1.1_preventive",
                "RD_GEN_GENERATOR_BE_1.2_preventive",
                "RD_GEN_GENERATOR_FR_2_preventive",
                "RD_GEN_GENERATOR_FR_1_preventive");

        InjectionRangeAction action = crac.getInjectionRangeAction("RD_GEN_GENERATOR_BE_1.1_preventive");
        assertThat(action.getActivationCost().get()).isEqualTo(100);
        assertThat(action.getVariationCost(VariationDirection.DOWN).get()).isEqualTo(2);
        assertThat(action.getVariationCost(VariationDirection.UP).get()).isEqualTo(2);
    }

    @Test
    void testRedispatchHelpMessage() {
        StringBuilder output = new StringBuilder();
        HelpAppendable helpAppendable = new TextHelpAppendable(output);

        HelpFormatter formatter = HelpFormatter.builder()
                .setHelpAppendable(helpAppendable)
                .get();

        String[] args = {"-h"};
        CommandLineHelper.parseRedispatchCommandLineOptions(args, formatter);
        String helpOutput = output.toString();
        assertThat(helpOutput).isEqualTo("""
              usage:  java -jar TopRao.jar <command> [-c <arg>] -g <arg> [-h] [-l <arg>]
                 -n <arg> -o <arg> [-r <arg>] [-t <arg>]

                             Options                     Since           Description      \s
              -h, --help                                  --       Print this help message\s
              -g, --grid <arg>                            --       Path to the input grid \s
                                                                    IIDM file             \s
              -n, --n1_definition <arg>                   --       Path to the N-1        \s
                                                                    definition JSON file  \s
              -l, --lf_result <arg>                       --       Path to the load flow  \s
                                                                    results parquet file  \s
                                                                    (optional)            \s
              -t, --topological_action <arg>              --       String in JSON format of
                                                                    the forced preventive \s
                                                                    topological actions   \s
                                                                    (optional)            \s
              -r, --rao_parameters <arg>                  --       Path to the RAO        \s
                                                                    parameters JSON file  \s
                                                                    (optional)            \s
              -c, --crac_generation_parameters <arg>      --       Path to the crac       \s
                                                                    generation parameters \s
                                                                    JSON file (optional)  \s
              -o, --output <arg>                          --       Path to the desired    \s
                                                                    output directory      \s

             """);
    }

    @Test
    void testCracHelpMessage() {
        StringBuilder output = new StringBuilder();
        HelpAppendable helpAppendable = new TextHelpAppendable(output);

        HelpFormatter formatter = HelpFormatter.builder()
                .setHelpAppendable(helpAppendable)
                .get();

        String[] args = {"-h"};
        CommandLineHelper.parseCracGenerationCommandLineOptions(args, formatter);
        String helpOutput = output.toString();
        assertThat(helpOutput).isEqualTo("""
              usage:  java -jar TopRao.jar <command> [-c <arg>] -g <arg> [-h] [-l <arg>]
                 -n <arg> -o <arg>

                             Options                     Since           Description     \s
              -h, --help                                  --       Print this help message
              -g, --grid <arg>                            --       Path to the input grid\s
                                                                    IIDM file            \s
              -n, --n1_definition <arg>                   --       Path to the N-1       \s
                                                                    definition JSON file \s
              -l, --lf_result <arg>                       --       Path to the load flow \s
                                                                    results parquet file \s
                                                                    (optional)           \s
              -c, --crac_generation_parameters <arg>      --       Path to the crac      \s
                                                                    generation parameters\s
                                                                    JSON file (optional) \s
              -o, --output <arg>                          --       Path to the desired   \s
                                                                    output directory     \s

             """);
    }

    @Test
    void testMainNoCommand() {
        String[] args = {};
        assertThatExceptionOfType(UnsupportedOperationException.class)
                .isThrownBy(() -> Main.main(args))
                .withMessage("No command provided, supported commands are \"crac\" or \"redispatch\"");
    }

    @Test
    void testMainWrongCommand() {
        String[] args = {"compute"};
        assertThatExceptionOfType(UnsupportedOperationException.class)
                .isThrownBy(() -> Main.main(args))
                .withMessage("Command compute unsupported. Supported commands are \"crac\" or \"redispatch\"");
    }
}
