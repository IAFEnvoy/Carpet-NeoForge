package carpet.script;

import carpet.script.argument.FileArgument;
import net.minecraft.nbt.Tag;
import org.apache.commons.io.IOUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;

public record Module(String name, String code, boolean library) {
    public Module {
        Objects.requireNonNull(name);
        Objects.requireNonNull(code);
    }

    public static Module fromPath(Path path) {
        try {
            String name = pathName(path);
            String code = Files.readString(path);
            return new Module(name, code, isLibraryPath(path));
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to load JavaScript module", e);
        }
    }

    private static boolean isLibraryPath(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".lib.js");
    }

    public static boolean isAppPath(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".js") && !isLibraryPath(path);
    }

    public static String pathName(Path path) {
        return path.getFileName().toString().toLowerCase(Locale.ROOT).replaceFirst("(?:\\.lib)?\\.js$", "");
    }

    public static boolean matchesPath(Path path, String name, boolean allowLibraries) {
        return pathName(path).equalsIgnoreCase(name) && (isAppPath(path) || allowLibraries && isLibraryPath(path));
    }

    /**
     * Creates a new {@link Module} with an app located in Carpet's JAR.
     *
     * @param scriptName A {@link String} being the name of the script. The extension will be autocompleted
     * @param isLibrary  A {@link boolean} indicating whether or not the script is a library
     * @return The created {@link Module}
     */
    public static Module carpetNative(String scriptName, boolean isLibrary) {
        String path = "assets/carpet/scripts/" + scriptName + (isLibrary ? ".lib.js" : ".js");
        try {
            String code = IOUtils.toString(
                    Module.class.getClassLoader().getResourceAsStream(path),
                    StandardCharsets.UTF_8
            );
            return new Module(scriptName, code, isLibrary);
        } catch (IOException e) {
            throw new IllegalArgumentException("Failed to load bundled module", e);
        }
    }

    public static Tag getData(Module module, ScriptServer scriptServer) {
        Path dataFile = resolveResource(module, scriptServer);
        if (dataFile == null || !Files.exists(dataFile) || !(Files.isRegularFile(dataFile))) {
            return null;
        }
        synchronized (FileArgument.writeIOSync) {
            return FileArgument.readTag(dataFile);
        }
    }

    public static void saveData(Module module, Tag globalState, ScriptServer scriptServer) {
        Path dataFile = resolveResource(module, scriptServer);
        if (dataFile == null) {
            return;
        }
        if (!Files.exists(dataFile.getParent())) {
            try {
                Files.createDirectories(dataFile.getParent());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        synchronized (FileArgument.writeIOSync) {
            FileArgument.writeTagDisk(globalState, dataFile, false);
        }
    }

    private static Path resolveResource(Module module, ScriptServer scriptServer) {
        return module == null ? null : scriptServer.resolveResource(module.name() + ".data.nbt");
    }
}
