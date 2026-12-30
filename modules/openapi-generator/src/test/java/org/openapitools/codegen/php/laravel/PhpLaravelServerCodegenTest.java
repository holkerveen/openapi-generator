package org.openapitools.codegen.php.laravel;

import org.openapitools.codegen.ClientOptInput;
import org.openapitools.codegen.DefaultGenerator;
import org.openapitools.codegen.TestUtils;
import org.openapitools.codegen.config.CodegenConfigurator;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PhpLaravelServerCodegenTest {

    /**
     * Parameters whose spec (wire) name is not already a valid camelCase PHP identifier must be read
     * from the request and validated under the wire name ({@code baseName}), not under the sanitized
     * PHP variable name ({@code paramName}). Otherwise the generated controller reads the wrong key
     * and the value is always null.
     */
    @Test
    public void shouldUseWireNameForRequestLookupsAndValidationKeys() throws Exception {
        Map<String, Object> properties = new HashMap<>();

        File output = Files.createTempDirectory("test").toFile();

        final CodegenConfigurator configurator = new CodegenConfigurator()
                .setGeneratorName("php-laravel")
                .setAdditionalProperties(properties)
                .setInputSpec("src/test/resources/3_0/php-laravel/petstore-with-fake-endpoints-models-for-testing.yaml")
                .setOutputDir(output.getAbsolutePath().replace("\\", "/"));

        final ClientOptInput clientOptInput = configurator.toClientOptInput();
        DefaultGenerator generator = new DefaultGenerator();
        List<File> files = generator.opts(clientOptInput).generate();

        TestUtils.ensureContainsFile(files, output, "Http/Controllers/FakeController.php");
        TestUtils.ensureContainsFile(files, output, "Http/Controllers/StoreController.php");
        TestUtils.ensureContainsFile(files, output, "Http/Controllers/UserController.php");

        Path fakeController = files.stream().filter(f -> f.getName().equals("FakeController.php")).findFirst().orElseThrow().toPath();

        // request accessors use the wire name (snake_case) while the local variable keeps the sanitized name
        TestUtils.assertFileContains(fakeController, "$filterClientName = $request->string('filter_client_name')->value();");
        TestUtils.assertFileContains(fakeController, "$filterUserIds = $request->get('filter_user_ids');");
        TestUtils.assertFileContains(fakeController, "$clientId = $request->integer('client_id');");

        // validation rule keys must match $request->all(), i.e. the wire name
        TestUtils.assertFileContains(fakeController, "'filter_client_name' => [");
        TestUtils.assertFileContains(fakeController, "'filter_user_ids' => [");
        TestUtils.assertFileContains(fakeController, "'client_id' => [");

        // the buggy behaviour (reading under the sanitized identifier) must not reappear
        TestUtils.assertFileNotContains(fakeController, "$request->string('filterClientName')");
        TestUtils.assertFileNotContains(fakeController, "$request->get('filterUserIds')");
        TestUtils.assertFileNotContains(fakeController, "$request->integer('clientId')");

        // path parameters: the merged validation key and the rule key both use the wire name
        Path storeController = files.stream().filter(f -> f.getName().equals("StoreController.php")).findFirst().orElseThrow().toPath();
        TestUtils.assertFileContains(storeController, "'order_id' => $orderId,");
        TestUtils.assertFileContains(storeController, "'order_id' => [");

        // body parameters are out of scope and must stay byte-identical: no wire-name substitution for the request body
        Path userController = files.stream().filter(f -> f.getName().equals("UserController.php")).findFirst().orElseThrow().toPath();
        TestUtils.assertFileContains(userController, "$user = $request->get('user');");

        output.deleteOnExit();
    }

    /**
     * With normalizeArrayQueryParams enabled, non-exploded array query parameters must accept both
     * comma-separated values and PHP bracket notation (param[]=a&param[]=b): the generated code reads
     * them via collect()->flatten() before exploding, and the validation input is normalized the same
     * way so the 'array' rule passes for both notations.
     */
    @Test
    public void shouldNormalizeArrayQueryParamsWhenOptionIsEnabled() throws Exception {
        Map<String, Object> properties = new HashMap<>();
        properties.put("normalizeArrayQueryParams", true);

        File output = Files.createTempDirectory("test").toFile();

        final CodegenConfigurator configurator = new CodegenConfigurator()
                .setGeneratorName("php-laravel")
                .setAdditionalProperties(properties)
                .setInputSpec("src/test/resources/3_0/php-laravel/petstore-with-fake-endpoints-models-for-testing.yaml")
                .setOutputDir(output.getAbsolutePath().replace("\\", "/"));

        final ClientOptInput clientOptInput = configurator.toClientOptInput();
        DefaultGenerator generator = new DefaultGenerator();
        List<File> files = generator.opts(clientOptInput).generate();

        Path petController = files.stream().filter(f -> f.getName().equals("PetController.php")).findFirst().orElseThrow().toPath();

        // non-exploded (style: form, explode: false) array query parameter: CSV and bracket notation both become arrays
        TestUtils.assertFileContains(petController, "$status = $request->has('status') ? array_filter(explode(',', $request->collect('status')->flatten()->implode(','))) : null;");
        // the normalized value is merged into the validation input so the 'array' rule passes
        TestUtils.assertFileContains(petController, "'status' => $request->has('status') ? array_filter(explode(',', $request->collect('status')->flatten()->implode(','))) : null,");

        // exploded (multi) array query parameters keep the raw request value
        Path fakeController = files.stream().filter(f -> f.getName().equals("FakeController.php")).findFirst().orElseThrow().toPath();
        TestUtils.assertFileContains(fakeController, "$filterUserIds = $request->get('filter_user_ids');");

        // array body parameters are untouched
        Path userController = files.stream().filter(f -> f.getName().equals("UserController.php")).findFirst().orElseThrow().toPath();
        TestUtils.assertFileContains(userController, "$user = $request->get('user');");
        TestUtils.assertFileNotContains(userController, "collect('user')");

        output.deleteOnExit();
    }

    /**
     * Normalization is the default; opting out restores the previous behavior: raw request values
     * are passed through and no normalization is merged into the validation input.
     */
    @Test
    public void shouldNotNormalizeArrayQueryParamsWhenOptionIsDisabled() throws Exception {
        Map<String, Object> properties = new HashMap<>();
        properties.put("normalizeArrayQueryParams", false);

        File output = Files.createTempDirectory("test").toFile();

        final CodegenConfigurator configurator = new CodegenConfigurator()
                .setGeneratorName("php-laravel")
                .setAdditionalProperties(properties)
                .setInputSpec("src/test/resources/3_0/php-laravel/petstore-with-fake-endpoints-models-for-testing.yaml")
                .setOutputDir(output.getAbsolutePath().replace("\\", "/"));

        final ClientOptInput clientOptInput = configurator.toClientOptInput();
        DefaultGenerator generator = new DefaultGenerator();
        List<File> files = generator.opts(clientOptInput).generate();

        Path petController = files.stream().filter(f -> f.getName().equals("PetController.php")).findFirst().orElseThrow().toPath();
        TestUtils.assertFileContains(petController, "$status = $request->get('status');");
        TestUtils.assertFileNotContains(petController, "collect('status')");

        output.deleteOnExit();
    }

    /**
     * normalizeArrayQueryParams defaults to true: without any option, non-exploded array query
     * parameters are normalized.
     */
    @Test
    public void shouldNormalizeArrayQueryParamsByDefault() throws Exception {
        Map<String, Object> properties = new HashMap<>();

        File output = Files.createTempDirectory("test").toFile();

        final CodegenConfigurator configurator = new CodegenConfigurator()
                .setGeneratorName("php-laravel")
                .setAdditionalProperties(properties)
                .setInputSpec("src/test/resources/3_0/php-laravel/petstore-with-fake-endpoints-models-for-testing.yaml")
                .setOutputDir(output.getAbsolutePath().replace("\\", "/"));

        final ClientOptInput clientOptInput = configurator.toClientOptInput();
        DefaultGenerator generator = new DefaultGenerator();
        List<File> files = generator.opts(clientOptInput).generate();

        Path petController = files.stream().filter(f -> f.getName().equals("PetController.php")).findFirst().orElseThrow().toPath();
        TestUtils.assertFileContains(petController, "$status = $request->has('status') ? array_filter(explode(',', $request->collect('status')->flatten()->implode(','))) : null;");

        output.deleteOnExit();
    }
}
