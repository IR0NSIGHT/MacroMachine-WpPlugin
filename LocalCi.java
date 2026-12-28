import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Runs the CI's test command on the last commit, in an Ubuntu of its own in WSL.
 * The first run sets that Ubuntu up. Remove it with: wsl --unregister macromachine-ci
 */
public class LocalCi
{
    private static final String DISTRO = "macromachine-ci";
    private static final String UBUNTU = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/";
    private static final Path WORKFLOW = Path.of(".github/workflows/unit-test.yml");

    public static void main(String[] args) throws Exception {
        var command = Pattern.compile("run: (xvfb-run .*)").matcher(Files.readString(WORKFLOW));
        if (!command.find())
            throw new IllegalStateException("No xvfb-run command in " + WORKFLOW);
        if (!output("git", "status", "--porcelain").isBlank())
            System.out.println("Uncommitted changes are not tested.");
        String commit = output("git", "rev-parse", "HEAD").strip();

        // succeeds only in an Ubuntu that was set up to the end
        if (bash("test -f /root/ready") != 0)
            setUp();
        Path git = Path.of(output("git", "rev-parse", "--git-common-dir").strip()).toAbsolutePath().normalize();
        String repository = output("wsl", "-d", DISTRO, "--exec", "wslpath", "-a", git.toString().replace('\\', '/'))
                .strip();
        System.out.println("Testing " + commit.substring(0, 8) + ": " + command.group(1));
        // four processors, like the CI's machine
        int result = bash("""
                set -e
                git config --global safe.directory '*'
                test -d /root/repo || git init -q /root/repo
                cd /root/repo
                git fetch -q '%s' %s
                git checkout -qf --detach FETCH_HEAD
                git clean -qfdx
                taskset -c 0-3 %s </dev/null
                """.formatted(repository, commit, command.group(1).strip()));
        System.out.println("CI: " + (result == 0 ? "PASSED" : "FAILED") + " " + commit.substring(0, 8));
        System.exit(result == 0 ? 0 : 1);
    }

    private static void setUp() throws Exception {
        System.out.println("Setting up " + DISTRO);
        new ProcessBuilder("wsl", "--unregister", DISTRO).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start()
                .waitFor();
        var archives = Pattern.compile("ubuntu-base-[\\d.]+-base-amd64\\.tar\\.gz")
                .matcher(new String(open(UBUNTU).readAllBytes(), StandardCharsets.UTF_8));
        if (!archives.find())
            throw new IOException("No Ubuntu at " + UBUNTU);
        Path archive = Files.createTempFile("ubuntu", ".tar.gz");
        try (var download = open(UBUNTU + archives.group())) {
            Files.copy(download, archive, StandardCopyOption.REPLACE_EXISTING);
        }
        Path home = Files.createDirectories(Path.of(System.getenv("LOCALAPPDATA"), DISTRO));
        int imported = new ProcessBuilder("wsl", "--import", DISTRO, home.toString(), archive.toString(), "--version", "2")
                .inheritIO()
                .start()
                .waitFor();
        Files.delete(archive);
        if (imported != 0 || bash("""
                set -e
                export DEBIAN_FRONTEND=noninteractive
                apt-get update -qq </dev/null
                apt-get install -y -qq --no-install-recommends xvfb xauth openjdk-21-jdk maven git ca-certificates \
                    fontconfig fonts-noto-color-emoji libgl1 libxi6 libxtst6 libxrender1 </dev/null >/dev/null
                touch /root/ready
                """) != 0)
            throw new IOException("Could not set up " + DISTRO);
    }

    private static InputStream open(String url) throws IOException {
        return URI.create(url).toURL().openStream();
    }

    /** Over standard input: wsl.exe would change quotes and dollar signs. */
    private static int bash(String script) throws Exception {
        var process = new ProcessBuilder("wsl", "-d", DISTRO, "-u", "root", "--cd", "/", "--exec", "bash", "-s")
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .start();
        try (var input = process.getOutputStream()) {
            input.write(script.getBytes(StandardCharsets.UTF_8));
        }
        return process.waitFor();
    }

    private static String output(String... command) throws Exception {
        var process = new ProcessBuilder(List.of(command)).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0)
            throw new IOException(String.join(" ", command) + " failed");
        return output;
    }
}
