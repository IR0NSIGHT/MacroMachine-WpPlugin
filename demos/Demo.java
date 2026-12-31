import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Records demos in WorldPainter and films them for the website:
 *
 * <pre>
 * java demos/Demo.java setup                 once: WorldPainter's settings and brushes for demos
 * java demos/Demo.java record place-mountain perform it; Ctrl + Shift + F12 ends it
 * java demos/Demo.java film place-mountain   replays and films it; or: film all
 * java demos/Demo.java render place-mountain only the texts and cuts anew, from the last film
 * java demos/Demo.java film all de           in German: with sections.de.txt, to democlips/de
 * </pre>
 *
 * A demo is a folder beside this file with world.world, recording.txt and
 * sections.txt. Build the plugin first: mvn package. While a demo is filmed it
 * needs the real mouse, keyboard and screen.
 */
class Demo {
    static final Path DEMOS = Path.of(System.getProperty("jdk.launcher.sourcefile", "demos/Demo.java")).toAbsolutePath()
            .getParent();
    static final Path PROJECT = DEMOS.getParent();
    static final Path CLIPS = PROJECT.resolve("Output/democlips"), WORK = PROJECT.resolve("target/demos");
    static final Path WORLDPAINTER = Path.of(System.getenv().getOrDefault("WORLDPAINTER_HOME",
            "C:/Program Files/WorldPainter"));
    static final String[] BRUSH_PACKS = {"RockyHillBrushes_2k by Wernaert", "Shattered Peaks Brush Pack",
            "wernaert-david-gaea-banding-brushes"};
    static final int FILM_FPS = 30, CLIP_FPS = 20;
    /** Of the plugin and the texts in the clips; demos are recorded in English. */
    static String language = "en";

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ENGLISH); // names of keys
        String command = args.length == 0 ? "" : args[0];
        if (command.equals("setup")) {
            setup();
            return;
        }
        if (args.length < 2 || args.length > (command.equals("record") ? 2 : 3)
                || !List.of("record", "film", "render").contains(command)) {
            System.out.println("setup | record <demo> | film <demo>|all [de] | render <demo>|all [de]");
            System.exit(1);
        }
        if (args.length == 3) {
            language = args[2];
            Locale.setDefault(Locale.of(language));
        }
        if (command.equals("record")) {
            record(args[1]);
            return;
        }
        var broken = new ArrayList<String>();
        for (String demo : args[1].equals("all") ? demos() : List.of(args[1]))
            try {
                if (command.equals("film"))
                    film(demo);
                render(demo);
            } catch (Broken exception) {
                broken.add(demo + ": " + exception.getMessage());
                System.out.println("BROKEN " + broken.getLast() + " (its old clips stay)");
            }
        System.out.println(
                broken.isEmpty() ? "All clips are in " + own(CLIPS) : "Broken:\n  " + String.join("\n  ", broken));
        System.exit(broken.isEmpty() ? 0 : 2);
    }

    static final class Broken extends Exception {
        Broken(String message) {
            super(message);
        }
    }

    /** English is in the folder itself, another language in one of its own. */
    static Path own(Path folder) {
        return language.equals("en") ? folder : folder.resolve(language);
    }

    static List<String> demos() throws IOException {
        try (Stream<Path> folders = Files.list(DEMOS)) {
            return folders.filter(folder -> Files.exists(folder.resolve("recording.txt")))
                    .map(folder -> folder.getFileName().toString()).sorted().toList();
        }
    }

    // ---- WorldPainter ----

    static void setup() throws IOException {
        Path own = Path.of(System.getenv("APPDATA"), "WorldPainter", "brushes"),
                demo = Path.of(System.getenv("APPDATA"), "WorldPainter [DEMO]", "brushes");
        for (String pack : BRUSH_PACKS) {
            if (!Files.isDirectory(own.resolve(pack)))
                throw new IOException("Missing brush pack: " + own.resolve(pack));
            Files.createDirectories(demo.resolve(pack));
            try (Stream<Path> images = Files.list(own.resolve(pack))) {
                for (Path image : (Iterable<Path>) images::iterator)
                    Files.copy(image, demo.resolve(pack).resolve(image.getFileName()),
                            StandardCopyOption.REPLACE_EXISTING);
            }
        }
        System.out.println("Brushes for demos are in " + demo);
    }

    /** WorldPainter with the plugin as it was built last, and a copy of the demo's world. */
    static Process worldPainter(String mode, String demo, Path log) throws IOException {
        Path folder = DEMOS.resolve(demo), work = Files.createDirectories(own(WORK).resolve(demo));
        Path world = work.resolve(demo + ".world");
        Files.copy(folder.resolve("world.world"), world, StandardCopyOption.REPLACE_EXISTING);
        var classpath = new ArrayList<String>();
        // its libraries in the order of its launcher: some replace classes of others
        Matcher library = Pattern.compile("lib\\\\([\\w.-]+\\.jar)").matcher(
                new String(Files.readAllBytes(WORLDPAINTER.resolve("worldpainter.exe")), StandardCharsets.ISO_8859_1));
        while (library.find())
            if (!library.group(1).equals("tools.jar")) // of an old Java
                classpath.add(WORLDPAINTER.resolve("lib").resolve(library.group(1)).toString());
        classpath.add(WORLDPAINTER.resolve(".install4j/i4jruntime.jar").toString());
        // the plugin after WorldPainter, as when it is installed
        try (Stream<Path> built = Files.list(PROJECT.resolve("target"))) {
            classpath.add(built.filter(file -> file.getFileName().toString().matches("Macro-Machine-Plugin-[\\d.]+\\.jar"))
                    .max(Comparator.comparingLong(file -> file.toFile().lastModified())).orElseThrow(() -> new IOException("Build the plugin first: mvn package")).toString());
        }
        classpath.add(PROJECT.resolve("target/test-classes").toString()); // last: it has a stand-in for WorldPainter's App
        var command = new ArrayList<>(List.of(ProcessHandle.current().info().command().orElse("java"), "-Xmx5g",
                "-Dorg.pepsoft.worldpainter.classifier=demo", "-Dmacromachine.language=" + language,
                "-Djava.library.path=" + WORLDPAINTER.resolve("bin")));
        for (String exported : new String[]{"com.sun.java.swing.plaf.windows", "javax.swing.plaf.synth",
                "sun.awt.shell", "sun.swing", "sun.awt", "sun.awt.windows", "sun.awt.image"})
            command.addAll(List.of("--add-exports", "java.desktop/" + exported + "=ALL-UNNAMED"));
        command.addAll(List.of("--add-exports", "java.base/sun.security.action=ALL-UNNAMED", "-cp",
                String.join(File.pathSeparator, classpath), "org.ironsight.wpplugin.macromachine.Demo.DemoMain", mode,
                folder.resolve("recording.txt").toString(), world.toString()));
        if (log != null)
            command.add(log.toString());
        return new ProcessBuilder(command).directory(work.toFile())
                .redirectError(work.resolve("worldpainter.log").toFile()).start();
    }

    /** The next line WorldPainter's process writes for us, without "DEMO"; null when it ended. */
    static String next(BufferedReader from) throws IOException {
        for (String line; (line = from.readLine()) != null;)
            if (line.startsWith("DEMO "))
                return line.substring(5);
        return null;
    }

    static void record(String demo) throws Exception {
        if (!Files.exists(DEMOS.resolve(demo).resolve("world.world")))
            throw new IOException("Save the world to begin with as " + DEMOS.resolve(demo).resolve("world.world"));
        Process process = worldPainter("record", demo, null);
        try (var lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = next(lines)) != null;)
                if (line.equals("recording"))
                    System.out.println("Recording. Perform the demo, then press Ctrl + Shift + F12.");
        }
        process.waitFor();
        System.out.println("Recorded: " + DEMOS.resolve(demo).resolve("recording.txt"));
    }

    // ---- filming ----

    static void film(String demo) throws Exception {
        Path work = Files.createDirectories(own(WORK).resolve(demo)), log = work.resolve("play.log");
        Process process = worldPainter("play", demo, log);
        Process camera = null;
        try (var lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = next(lines)) != null;) {
                if (line.startsWith("filmed ")) {
                    String[] area = line.split(" ");
                    double scale = Double.parseDouble(area[5]);
                    int[] pixels = new int[4];
                    for (int i = 0; i < 4; i++)
                        pixels[i] = (int) Math.round(Integer.parseInt(area[i + 1]) * scale);
                    var began = new CompletableFuture<String>();
                    camera = camera(pixels, work.resolve("film.mkv"), began);
                    Files.writeString(work.resolve("film.txt"), began.get(5, TimeUnit.SECONDS) + " " + area[1] + " "
                            + area[2] + " " + scale + " " + pixels[2] + " " + pixels[3]);
                    process.getOutputStream().write('\n');
                    process.getOutputStream().flush();
                    System.out.println("Filming " + demo + ": hands off the mouse and keyboard");
                } else if (line.startsWith("step "))
                    System.out.println("  " + line);
                else if (line.startsWith("broken "))
                    throw new Broken(line.substring(7));
                else if (line.equals("done"))
                    return;
            }
            throw new Broken("WorldPainter ended, see " + work.resolve("worldpainter.log"));
        } finally {
            process.destroyForcibly();
            if (camera != null) {
                camera.getOutputStream().write('q');
                camera.getOutputStream().flush();
                if (!camera.waitFor(5, TimeUnit.SECONDS))
                    camera.destroyForcibly();
            }
        }
    }

    /**
     * Films a part of the screen without the mouse. Its pictures carry the time of
     * day, as the player's log does.
     *
     * @param began
     *            gets the time of the first picture
     */
    static Process camera(int[] area, Path film, CompletableFuture<String> began) throws IOException {
        Process camera = new ProcessBuilder("ffmpeg", "-hide_banner", "-nostats", "-y", "-f", "gdigrab", "-draw_mouse",
                "0", "-framerate", "" + FILM_FPS, "-offset_x", "" + area[0], "-offset_y", "" + area[1], "-video_size",
                area[2] + "x" + area[3], "-i", "desktop", "-c:v", "libx264rgb", "-preset", "ultrafast", "-qp", "0",
                film.toString()).redirectErrorStream(true).start();
        Thread.ofPlatform().daemon().start(() -> {
            try (var lines = camera.inputReader()) {
                for (String line; (line = lines.readLine()) != null;)
                    if (line.contains("start: "))
                        began.complete(line.replaceAll(".*start: ([\\d.]+).*", "$1"));
                began.completeExceptionally(new IOException("ffmpeg did not film"));
            } catch (IOException exception) {
                began.completeExceptionally(exception);
            }
        });
        return camera;
    }

    // ---- cutting and drawing ----

    /** @param from the step it begins with */
    record Caption(int from, String text) {
    }

    record Section(String title, List<Caption> captions) {
        int from() {
            return captions.getFirst().from;
        }
    }

    /** "# Title" begins a section, "12 Text" a text at step 12; a number alone ends the text before. */
    static List<Section> sections(String demo) throws IOException {
        // titles are the names of the clips, the same in every language
        Path file = DEMOS.resolve(demo).resolve(language.equals("en") ? "sections.txt" : "sections." + language + ".txt");
        if (!Files.exists(file) && !language.equals("en"))
            throw new IOException("Translate sections.txt first: " + file);
        if (!Files.exists(file))
            return List.of(new Section(demo, List.of(new Caption(0, ""))));
        var sections = new ArrayList<Section>();
        for (String line : Files.readAllLines(file)) {
            if (line.startsWith("# "))
                sections.add(new Section(line.substring(2).strip(), new ArrayList<>()));
            else if (!line.isBlank()) {
                String[] parts = line.strip().split("\\s+", 2);
                sections.getLast().captions.add(new Caption(Integer.parseInt(parts[0]), parts.length > 1 ? parts[1] : ""));
            }
        }
        return sections;
    }

    /** What the player logged, with times in milliseconds of the film without its waits. */
    static final class Log {
        final double originX, originY, scale;
        final int width, height;
        /** Of the first picture. */
        final double filmed;
        final List<long[]> waits = new ArrayList<>();
        final TreeMap<Double, double[]> mouse = new TreeMap<>();
        final List<Event> events = new ArrayList<>();
        final TreeMap<Integer, Double> steps = new TreeMap<>();
        double end;

        record Event(double at, String what, int value) {
        }

        Log(Path work) throws IOException {
            String[] film = Files.readString(work.resolve("film.txt")).split(" ");
            filmed = Double.parseDouble(film[0]) * 1000;
            originX = Double.parseDouble(film[1]);
            originY = Double.parseDouble(film[2]);
            scale = Double.parseDouble(film[3]);
            width = Integer.parseInt(film[4]);
            height = Integer.parseInt(film[5]);
            List<String[]> lines = Files.readAllLines(work.resolve("play.log")).stream().map(line -> line.split(" "))
                    .toList();
            for (String[] line : lines)
                if (line[1].equals("waited"))
                    waits.add(new long[]{Long.parseLong(line[2]), Long.parseLong(line[0])});
            for (String[] line : lines) {
                double at = cut(Long.parseLong(line[0]));
                switch (line[1]) {
                    case "move" -> mouse.put(at, new double[]{(Double.parseDouble(line[2]) - originX) * scale,
                            (Double.parseDouble(line[3]) - originY) * scale});
                    case "step" -> steps.put(Integer.parseInt(line[2]), at);
                    case "end" -> end = at;
                    case "press", "release", "wheel", "keydown", "keyup" ->
                        events.add(new Event(at, line[1], Integer.parseInt(line[2])));
                    default -> {
                    }
                }
            }
        }

        /** A time of day as time of the film without the waits before it. */
        double cut(double time) {
            double cut = time - filmed;
            for (long[] wait : waits)
                cut -= Math.clamp(time - wait[0], 0, wait[1] - wait[0]);
            return cut;
        }

        boolean waiting(double time) {
            return waits.stream().anyMatch(wait -> time > wait[0] && time < wait[1]);
        }

        double[] mouse(double at) {
            var before = mouse.floorEntry(at);
            var after = mouse.ceilingEntry(at);
            if (before == null || after == null)
                return before != null ? before.getValue() : after == null ? new double[]{-99, -99} : after.getValue();
            double span = after.getKey() - before.getKey(), part = span == 0 ? 0 : (at - before.getKey()) / span;
            return new double[]{before.getValue()[0] + part * (after.getValue()[0] - before.getValue()[0]),
                    before.getValue()[1] + part * (after.getValue()[1] - before.getValue()[1])};
        }
    }

    static void render(String demo) throws Exception {
        Path work = own(WORK).resolve(demo);
        var log = new Log(work);
        List<Section> sections = sections(demo);
        var fresh = new ArrayList<Path>();
        var rendering = new ArrayList<FutureTask<Void>>();
        for (int i = 0; i < sections.size(); i++) {
            Section section = sections.get(i);
            double from = Math.max(0, log.steps.ceilingEntry(section.from()).getValue() - (i == 0 ? 1_500 : 500));
            double to = i + 1 < sections.size()
                    ? log.steps.ceilingEntry(sections.get(i + 1).from()).getValue() - 500
                    : log.end;
            String name = section.title.equals(demo) ? demo
                    : demo + "-" + section.title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
            Path clip = work.resolve(name + ".webp");
            fresh.add(clip);
            fresh.add(webm(clip));
            var task = new FutureTask<Void>(() -> {
                render(work.resolve("film.mkv"), log, section, from, to, clip);
                System.out.printf(Locale.ROOT, "%s: %.0f s, %.1f MB, as WebM %.1f MB%n", clip.getFileName(),
                        (to - from) / 1000, Files.size(clip) / 1048576.0, Files.size(webm(clip)) / 1048576.0);
                return null;
            });
            rendering.add(task);
            Thread.ofPlatform().daemon().start(task); // WebP is written by one core per clip
        }
        for (var task : rendering)
            task.get();
        // only when all of them are there
        Path clips = Files.createDirectories(own(CLIPS));
        for (Path clip : fresh)
            Files.copy(clip, clips.resolve(clip.getFileName()), StandardCopyOption.REPLACE_EXISTING);
    }

    /** The same clip as a video, for the website. */
    static Path webm(Path clip) {
        return clip.resolveSibling(clip.getFileName().toString().replaceFirst("\\.webp$", ".webm"));
    }

    static void render(Path film, Log log, Section section, double from, double to, Path clip) throws Exception {
        String size = log.width + "x" + log.height;
        // a time without the waits is never later in the film than it says, so nothing is missed
        int first = (int) (from / 1000 * FILM_FPS);
        Process reader = new ProcessBuilder("ffmpeg", "-hide_banner", "-loglevel", "error", "-ss",
                String.format(Locale.ROOT, "%.4f", (double) first / FILM_FPS), "-i", film.toString(),
                "-fps_mode", "cfr", "-r", "" + FILM_FPS, "-f", "rawvideo", "-pix_fmt", "bgr0", "-")
                // complains when the rest of the film is not read
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        Process writer = new ProcessBuilder("ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-f", "rawvideo",
                "-pix_fmt", "bgr0", "-s", size, "-r", "" + FILM_FPS, "-i", "-", "-vf", "fps=" + CLIP_FPS, "-c:v",
                "libwebp_anim", "-quality", "80", "-compression_level", "4", "-loop", "0", clip.toString(), "-vf",
                "fps=" + CLIP_FPS + ",format=yuv420p", "-c:v", "libvpx-vp9", "-crf", "30", "-b:v", "0", "-row-mt", "1",
                "-cpu-used", "3", webm(clip).toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        var picture = new BufferedImage(log.width, log.height, BufferedImage.TYPE_INT_RGB);
        int[] pixels = ((DataBufferInt) picture.getRaster().getDataBuffer()).getData();
        var bytes = new byte[pixels.length * 4];
        var ints = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        double reached = 0, shown = from;
        for (Caption caption : section.captions)
            if (log.steps.ceilingEntry(caption.from) != null)
                shown = Math.max(shown, log.steps.ceilingEntry(caption.from).getValue());
        try (var in = new DataInputStream(reader.getInputStream()); var out = writer.getOutputStream()) {
            for (int frame = first;; frame++) {
                try {
                    // in small pieces: Java sets aside as much as asked for, for each few KB from the pipe
                    for (int piece = 0; piece < bytes.length; piece += 8192)
                        in.readFully(bytes, piece, Math.min(8192, bytes.length - piece));
                } catch (EOFException filmEnds) {
                    if (reached < to - 500)
                        throw new IOException("the film ends too early: " + film);
                    break;
                }
                double time = log.filmed + frame * 1000.0 / FILM_FPS, at = log.cut(time);
                reached = at;
                if (at > to)
                    break;
                if (at < from || log.waiting(time))
                    continue;
                ints.rewind().get(pixels);
                Graphics2D g = picture.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                draw(g, log, section, at);
                g.dispose();
                ints.rewind().put(pixels);
                out.write(bytes);
            }
            // the last picture stays until the last text can be read
            ints.rewind().put(pixels);
            for (double at = to - shown; at < READ_MS; at += 1000.0 / FILM_FPS)
                out.write(bytes);
        } finally {
            reader.destroyForcibly();
        }
        if (writer.waitFor() != 0)
            throw new IOException("ffmpeg did not write " + clip);
    }

    static final Color SURFACE = new Color(28, 28, 30, 225), EDGE = new Color(255, 255, 255, 60),
            ACCENT = new Color(0xC4, 0xB5, 0xFD);
    static final int RING_MS = 450, KEY_MS = 1100, READ_MS = 2500;

    static void draw(Graphics2D g, Log log, Section section, double at) {
        double[] mouse = log.mouse(at);
        boolean held = false;
        double pressed = -1;
        var keys = new LinkedHashSet<String>();
        var down = new LinkedHashSet<Integer>();
        double shown = Double.NEGATIVE_INFINITY;
        for (Log.Event event : log.events) {
            if (event.at > at)
                break;
            switch (event.what) {
                case "press" -> {
                    held = true;
                    pressed = event.at;
                }
                case "release" -> held = false;
                case "wheel" -> {
                    String wheel = language.equals("de") ? "Mausrad" : "Mouse wheel";
                    if (at - shown > KEY_MS || !keys.contains(wheel))
                        keys.clear();
                    keys.add(wheel);
                    shown = event.at;
                }
                case "keydown" -> {
                    if (down.isEmpty())
                        keys.clear();
                    if (down.add(event.value))
                        keys.add(KeyEvent.getKeyText(event.value));
                    shown = event.at;
                }
                case "keyup" -> down.remove(event.value);
                default -> {
                }
            }
        }
        double ring = (at - pressed) / RING_MS;
        if (held) {
            g.setColor(new Color(0xC4, 0xB5, 0xFD, 90));
            g.fill(circle(mouse, 20));
        }
        if (pressed >= 0 && ring < 1) {
            g.setColor(new Color(0xC4, 0xB5, 0xFD, (int) (255 * (1 - ring))));
            g.setStroke(new BasicStroke(4));
            g.draw(circle(mouse, 14 + 26 * ring));
        }
        arrow(g, mouse);

        int left = 14, bottom = log.height - 14; // over the status bar: messages and controls of the tools stay visible
        String text = "";
        for (Caption caption : section.captions)
            if (log.steps.ceilingEntry(caption.from) != null && log.steps.ceilingEntry(caption.from).getValue() <= at
                    || caption == section.captions.getFirst())
                text = caption.text;
        if (!text.isEmpty())
            bottom -= box(g, text, new Font("Segoe UI", Font.BOLD, 34), Color.WHITE, left, bottom, 26) + 12;
        if (!keys.isEmpty() && (at - shown < KEY_MS || !down.isEmpty()))
            box(g, String.join(" + ", keys), new Font("Segoe UI", Font.BOLD, 26), ACCENT, left, bottom, 18);
    }

    static Ellipse2D circle(double[] centre, double radius) {
        return new Ellipse2D.Double(centre[0] - radius, centre[1] - radius, 2 * radius, 2 * radius);
    }

    /** Its height. */
    static int box(Graphics2D g, String text, Font font, Color colour, int left, int bottom, int padding) {
        g.setFont(font);
        FontMetrics metrics = g.getFontMetrics();
        int width = metrics.stringWidth(text) + 2 * padding, height = metrics.getHeight() + padding;
        var box = new RoundRectangle2D.Double(left, bottom - height, width, height, 18, 18);
        g.setColor(SURFACE);
        g.fill(box);
        g.setColor(EDGE);
        g.setStroke(new BasicStroke(1.5f));
        g.draw(box);
        g.setColor(colour);
        g.drawString(text, left + padding, bottom - height + padding / 2f + metrics.getAscent());
        return height;
    }

    static void arrow(Graphics2D g, double[] tip) {
        var arrow = new Path2D.Double();
        double[][] corners = {{0, 0}, {0, 17}, {3.9, 13.6}, {6.5, 19.6}, {9.2, 18.4}, {6.6, 12.6}, {11.8, 12.2}};
        arrow.moveTo(0, 0);
        for (double[] corner : corners)
            arrow.lineTo(corner[0], corner[1]);
        arrow.closePath();
        var place = AffineTransform.getTranslateInstance(tip[0], tip[1]);
        place.scale(1.9, 1.9);
        var shape = place.createTransformedShape(arrow);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.setColor(Color.BLACK);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
    }
}
