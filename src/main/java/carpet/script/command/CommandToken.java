package carpet.script.command;

import carpet.script.CarpetScriptHost;
import carpet.script.value.FunctionValue;
import com.google.common.collect.Lists;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import org.jspecify.annotations.Nullable;

import java.util.*;

import static net.minecraft.commands.Commands.literal;

public class CommandToken implements Comparable<CommandToken> {
    public final String surface;
    public final boolean isArgument;
    @Nullable
    public final CommandArgument type;

    private CommandToken(String surface, @Nullable CommandArgument type) {
        this.surface = surface;
        this.type = type;
        this.isArgument = type != null;
    }

    @Nullable
    public static CommandToken getToken(String source, CarpetScriptHost host) {
        // todo add more type checking and return null
        if (!source.startsWith("<")) {
            return source.matches("[_a-zA-Z]+") ? new CommandToken(source, null) : null;
        }
        source = source.substring(1, source.length() - 1);
        return source.matches("[_a-zA-Z]+") ? new CommandToken(source, CommandArgument.getTypeForArgument(source, host)) : null;
    }

    public static List<CommandToken> parseSpec(String spec, CarpetScriptHost host) throws CommandSyntaxException {
        spec = spec.trim();
        if (spec.isEmpty()) {
            return Collections.emptyList();
        }
        List<CommandToken> elements = new ArrayList<>();
        HashSet<String> seenArgs = new HashSet<>();
        for (String el : spec.split("\\s+")) {
            CommandToken tok = getToken(el, host);
            if (tok == null) {
                throw CommandArgument.error("Unrecognized command token: " + el);
            }
            if (tok.isArgument) {
                if (seenArgs.contains(tok.surface)) {
                    throw CommandArgument.error("Repeated command argument: " + tok.surface + ", for '" + spec + "'. Argument names have to be unique");
                }
                seenArgs.add(tok.surface);
            }
            elements.add(tok);
        }
        return elements;
    }

    public static String specFromSignature(FunctionValue function) {
        List<String> tokens = Lists.newArrayList(function.getString());
        for (String arg : function.getArguments()) {
            tokens.add("<" + arg + ">");
        }
        return String.join(" ", tokens);
    }

    public ArgumentBuilder<CommandSourceStack, ?> getCommandNode(CarpetScriptHost host) throws CommandSyntaxException {
        return this.isArgument ? CommandArgument.argumentNode(this.surface, host) : literal(this.surface);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || this.getClass() != o.getClass()) {
            return false;
        }
        CommandToken that = (CommandToken) o;
        return this.surface.equals(that.surface) &&
                Objects.equals(this.type, that.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(this.surface, this.type);
    }

    @Override
    public int compareTo(CommandToken o) {
        if (this.isArgument && !o.isArgument) {
            return 1;
        }
        if (!this.isArgument && o.isArgument) {
            return -1;
        }
        return this.surface.compareTo(o.surface);
    }
}
