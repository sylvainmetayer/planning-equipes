package dev.sylvain.planning.solver.batch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.sylvain.planning.solver.ConstraintCatalog;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.security.cert.Certificate;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The folder of jars named by {@code RULE_BATCHES_DIR}: a batch compiled and
 * packed on the spot, as an operator's jar is, found by the loader that
 * {@link RuleBatches} puts over the folder — no batch on this JVM's classpath.
 */
class RuleBatchesDirectoryTest {

    private static final String SOURCE = """
            package sample;

            import dev.sylvain.planning.solver.ConstraintCatalog.Niveau;
            import dev.sylvain.planning.solver.batch.*;
            import java.util.List;

            public final class FolderBatch implements RuleBatch {
                public String name() { return "folder-batch"; }
                public List<SingleSeatRule> rules() { return List.of(new SingleSeatRule() {
                    public String name() { return "regleDuDossier"; }
                    public Niveau defaultLevel() { return Niveau.SOFT; }
                    public String category() { return "Préférences"; }
                    public String descriptionFrench() { return "Une règle du dossier."; }
                    public String descriptionEnglish() { return "A rule of the folder."; }
                    public String shortLabelFrench() { return "Règle du dossier"; }
                    public String shortLabelEnglish() { return "Folder rule"; }
                    public int penalty(SeatView seat, PersonView person) { return 1; }
                }); }
            }
            """;

    @TempDir
    Path folder;

    @Test
    void aJarOfTheFolderIsLoadedThroughItsOwnLoaderAndSeenByTheFingerprint() throws IOException {
        jar("batch.jar", true);

        RuleBatches.Found found = RuleBatches.find(Set.of(), folder.toString());

        assertThat(found.rules()).singleElement().satisfies(rule -> {
            assertThat(rule.name()).isEqualTo("regleDuDossier");
            assertThat(rule.getClass().getClassLoader()).isNotSameAs(RuleBatch.class.getClassLoader());
        });
        // The build is the digest of the jar the batch comes from: a rule rewritten under the same names moves it.
        assertThat(found.fingerprint())
                .containsExactly("folder-batch/regleDuDossier@" + digestOf(folder.resolve("batch.jar")));
        assertThat(found.owners()).containsEntry("regleDuDossier", "folder-batch");
    }

    @Test
    void theSameClassProvidedByTwoJarsIsRefusedNamingBoth() throws IOException {
        jar("a.jar", true);
        jar("b.jar", true);

        assertThatThrownBy(() -> RuleBatches.find(Set.of(), folder.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sample.FolderBatch")
                .hasMessageContaining("b.jar")
                .hasMessageContaining("déjà fourni par a.jar");
    }

    @Test
    void noFolderIsTheClasspathAloneAndTheDefaultBuildLoadsNothing() {
        assertThat(RuleBatches.find(Set.of(), null).rules()).isEmpty();
        assertThat(RuleBatches.find(Set.of(), " ").rules()).isEmpty();
        assertThat(ConstraintCatalog.batchRules()).isEmpty();
        assertThat(RuleBatches.fingerprint()).isEmpty();
    }

    @Test
    void aBatchTheClasspathAlreadyProvidesIsRefusedNamingIt() throws IOException {
        // the class is visible to the contract's loader (it is a test class): the ServiceLoader would drop the jar's
        jar("shadowed.jar", ExampleSundayBatch.class.getName() + "\n");

        assertThatThrownBy(() -> RuleBatches.find(Set.of(), folder.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(ExampleSundayBatch.class.getName())
                .hasMessageContaining("shadowed.jar")
                .hasMessageContaining("déjà fourni par la classpath de l'application");
    }

    @Test
    void aServiceFileNamingTheSameClassTwiceIsToleratedLikeTheServiceLoaderDoes() throws IOException {
        jar("twice.jar", "sample.FolderBatch\n# again\nsample.FolderBatch\n");

        assertThat(RuleBatches.find(Set.of(), folder.toString()).rules()).hasSize(1);
    }

    @Test
    void aCodeSourceThatIsNotAReadableFileFallsBackToTheNamesInsteadOfRefusingToStart() throws Exception {
        assertThat(RuleBatches.build(
                        new CodeSource(URI.create("jar:file:/nowhere/x.jar!/").toURL(), (Certificate[]) null)))
                .isEqualTo("classes");
        assertThat(RuleBatches.build(new CodeSource(URI.create("jrt:/java.base").toURL(), (Certificate[]) null)))
                .isEqualTo("classes");
        assertThat(RuleBatches.build((CodeSource) null)).isEqualTo("classes");
    }

    @Test
    void aRuleOfTheFolderTakingTheNameOfAnotherIsRefused() throws IOException {
        jar("batch.jar", true);

        assertThatThrownBy(() -> RuleBatches.find(Set.of("regleDuDossier"), folder.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("regleDuDossier")
                .hasMessageContaining("folder-batch");
    }

    @Test
    void aJarWithoutABatchRefusesTheStartupNamingIt() throws IOException {
        jar("not-a-batch.jar", false);

        assertThatThrownBy(() -> RuleBatches.find(Set.of(), folder.toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("RULE_BATCHES_DIR")
                .hasMessageContaining("not-a-batch.jar")
                .hasMessageContaining("ne porte aucun lot de règles");
    }

    @Test
    void anUnreadableOrEmptyFolderRefusesTheStartup() throws IOException {
        assertThatThrownBy(() ->
                        RuleBatches.find(Set.of(), folder.resolve("absent").toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("n'est pas un dossier lisible");
        assertThatThrownBy(() -> RuleBatches.find(Set.of(), folder.toString()))
                .hasMessageContaining("ne contient aucun .jar");
        Path notAJar = Files.writeString(folder.resolve("broken.jar"), "not a zip");
        assertThatThrownBy(() -> RuleBatches.find(Set.of(), folder.toString()))
                .hasMessageContaining(notAJar.getFileName().toString());
    }

    /** Compiles {@link #SOURCE} against this JVM's classpath and packs it, with or without the services file. */
    private void jar(String name, boolean withBatch) throws IOException {
        jar(name, withBatch ? "sample.FolderBatch\n" : null);
    }

    /** The same jar, its services file holding {@code services} ({@code null}: no such file). */
    private void jar(String name, String services) throws IOException {
        Path sources = Files.createDirectories(folder.resolveSibling(folder.getFileName() + "-src"));
        Path java = Files.createDirectories(sources.resolve("sample")).resolve("FolderBatch.java");
        Files.writeString(java, SOURCE, StandardCharsets.UTF_8);
        Path classes = Files.createDirectories(sources.resolve("out"));
        int status = ToolProvider.getSystemJavaCompiler()
                .run(
                        null,
                        null,
                        null,
                        "-encoding",
                        "UTF-8",
                        "-classpath",
                        System.getProperty("java.class.path"),
                        "-d",
                        classes.toString(),
                        java.toString());
        assertThat(status).as("the sample batch compiles").isZero();
        try (OutputStream out = Files.newOutputStream(folder.resolve(name));
                JarOutputStream jar = new JarOutputStream(out)) {
            if (services != null) {
                put(jar, "META-INF/services/" + RuleBatch.class.getName(), services.getBytes(StandardCharsets.UTF_8));
            }
            put(jar, "sample/FolderBatch.class", Files.readAllBytes(classes.resolve("sample/FolderBatch.class")));
            for (Path inner : List.copyOf(Files.list(classes.resolve("sample")).toList())) {
                String entry = "sample/" + inner.getFileName();
                if (!entry.equals("sample/FolderBatch.class")) {
                    put(jar, entry, Files.readAllBytes(inner));
                }
            }
        }
    }

    private static String digestOf(Path file) throws IOException {
        try {
            return java.util.HexFormat.of()
                    .formatHex(
                            java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)))
                    .substring(0, 12);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void put(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        jar.putNextEntry(new JarEntry(name));
        jar.write(bytes);
        jar.closeEntry();
    }
}
