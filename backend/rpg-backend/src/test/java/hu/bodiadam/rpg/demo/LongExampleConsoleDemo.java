package hu.bodiadam.rpg.demo;

import hu.bodiadam.rpg.dsl.parser.DslParserFacade;
import hu.bodiadam.rpg.dsl.validation.GameDefinitionSemanticValidator;
import hu.bodiadam.rpg.engine.ActionExecutor;
import hu.bodiadam.rpg.engine.ConditionEvaluator;
import hu.bodiadam.rpg.engine.EngineResult;
import hu.bodiadam.rpg.engine.ExpressionEvaluator;
import hu.bodiadam.rpg.engine.GameEngine;
import hu.bodiadam.rpg.runtime.GameStateFactory;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.random.RandomGenerator;

public class LongExampleConsoleDemo {

    public static void main(String[] args) {
        if (args.length > 1) {
            System.out.println("Usage: LongExampleConsoleDemo [seed]");
            return;
        }

        long seed = 0;

        if (args.length == 1) {
            try {
                seed = Long.parseLong(args[0]);
            } catch (NumberFormatException exception) {
                System.out.println("Seed must be an integer.");
                return;
            }
        }

        System.out.println("Seed: " + seed);
        run(System.in, System.out, new Random(seed));
    }

    static void run(
            InputStream input,
            PrintStream output,
            RandomGenerator randomGenerator) {

        if (input == null) {
            throw new IllegalArgumentException("input must not be null");
        }
        if (output == null) {
            throw new IllegalArgumentException("output must not be null");
        }
        if (randomGenerator == null) {
            throw new IllegalArgumentException(
                    "randomGenerator must not be null");
        }

        output.println("=== RPG DSL long example ===");

        try {
            String source;

            try (var resource = LongExampleConsoleDemo.class
                    .getResourceAsStream("/examples/long_example.dsl")) {

                if (resource == null) {
                    output.println(
                            "Missing resource: /examples/long_example.dsl");
                    return;
                }

                source = new String(
                        resource.readAllBytes(),
                        StandardCharsets.UTF_8);
            }

            var parser = new DslParserFacade();
            var program = parser.parseTree(source);
            var definition = parser.build(program);

            var validator = new GameDefinitionSemanticValidator();
            var validation = validator.validate(program, definition);

            boolean hasErrors = false;

            for (var diagnostic : validation.diagnostics()) {
                output.printf(
                        "[%s] %s at %d:%d - %s%n",
                        diagnostic.severity(),
                        diagnostic.code(),
                        diagnostic.line(),
                        diagnostic.character(),
                        diagnostic.message());

                if ("ERROR".equalsIgnoreCase(
                        diagnostic.severity().toString())) {
                    hasErrors = true;
                }
            }

            if (hasErrors) {
                output.println("Semantic validation failed.");
                return;
            }

            var expressionEvaluator = new ExpressionEvaluator();
            var conditionEvaluator = new ConditionEvaluator(
                    expressionEvaluator);
            var actionExecutor = new ActionExecutor(
                    expressionEvaluator,
                    conditionEvaluator,
                    randomGenerator);
            var engine = new GameEngine(
                    new GameStateFactory(),
                    actionExecutor,
                    conditionEvaluator,
                    randomGenerator);

            var result = engine.start(definition);
            var reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8));

            printOutputs(result, output);

            while (true) {
                printState(result, output);

                if (result.finished()) {
                    output.println("Game finished.");
                    return;
                }

                var intents = result.availableIntents();

                if (intents.isEmpty()) {
                    output.println(
                            "Inconsistent state: non-terminal scene has no available intents.");
                    return;
                }

                output.println();
                output.println("[INTENTS]");

                for (int index = 0; index < intents.size(); index++) {
                    var intent = intents.get(index);

                    output.printf(
                            "%d. %s - %s%n",
                            index + 1,
                            intent.name(),
                            intent.description());
                }

                output.println("0. Exit demo");
                output.print("Choice: ");
                output.flush();

                String line = reader.readLine();

                if (line == null) {
                    output.println();
                    output.println("Demo closed.");
                    return;
                }

                String choice = line.strip();

                if (choice.equals("0")
                        || choice.equalsIgnoreCase("q")
                        || choice.equalsIgnoreCase("quit")) {
                    output.println("Demo closed.");
                    return;
                }

                int selected;

                try {
                    selected = Integer.parseInt(choice);
                } catch (NumberFormatException exception) {
                    output.println(
                            "Invalid input: enter an intent number or 0 to exit.");
                    continue;
                }

                if (selected < 1 || selected > intents.size()) {
                    output.printf(
                            "Invalid choice: enter a number between 1 and %d.%n",
                            intents.size());
                    continue;
                }

                var intent = intents.get(selected - 1);

                try {
                    var nextResult = engine.executeIntent(
                            definition,
                            result.state(),
                            intent.name());

                    result = nextResult;
                } catch (RuntimeException exception) {
                    output.printf(
                            "[ERROR] %s: %s%n",
                            exception.getClass().getSimpleName(),
                            exception.getMessage());
                    continue;
                }

                printOutputs(result, output);
            }
        } catch (IOException exception) {
            output.println("[ERROR] I/O failure: " + exception.getMessage());
        } catch (RuntimeException exception) {
            output.printf(
                    "[ERROR] %s: %s%n",
                    exception.getClass().getSimpleName(),
                    exception.getMessage());
        }
    }

    private static void printOutputs(
            EngineResult result,
            PrintStream output) {

        output.println();
        output.println("[OUTPUT]");

        for (String text : result.outputs()) {
            output.println(text);
        }
    }

    private static void printState(
            EngineResult result,
            PrintStream output) {

        output.println();
        output.println("[STATE]");
        output.println("Scene: " + result.state().currentSceneName());
        output.println("Finished: " + result.finished());
        output.println("Variables: " + result.state().variables());
        output.println("Inventory: " + result.state().inventory());
    }
}