import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Run a build tool without a shell or a pipe. Only stdout goes to a new file in the build scratch directory. */
final class BuildToolOutput {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("output, executable, [arguments...]");
        Path out = Path.of(args[0]);
        if (!out.isAbsolute() || !Path.of(args[1]).isAbsolute()) throw new IllegalArgumentException("Require absolute paths");
        Files.createFile(out);
        ProcessBuilder tool = new ProcessBuilder(Arrays.copyOfRange(args, 1, args.length));
        tool.inheritIO().redirectOutput(out.toFile());
        System.exit(tool.start().waitFor());
    }
}
