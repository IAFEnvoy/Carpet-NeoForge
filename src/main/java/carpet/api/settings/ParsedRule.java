package carpet.api.settings;

import carpet.utils.CommandHelper;
import carpet.utils.Messenger;
import carpet.utils.TranslationKeys;
import carpet.utils.Translations;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.apache.commons.lang3.ClassUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Function;

/**
 * Field-backed implementation of a rule declared with {@link Rule}.
 */
final class ParsedRule<T> implements CarpetRule<T> {
    private static final Map<Class<?>, FromStringConverter<?>> CONVERTERS = Map.ofEntries(
            Map.entry(String.class, value -> value),
            Map.entry(Boolean.class, value -> switch (value) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new InvalidRuleValueException("Invalid boolean value");
            }),
            numericalConverter(Integer.class, Integer::parseInt),
            numericalConverter(Double.class, Double::parseDouble),
            numericalConverter(Long.class, Long::parseLong),
            numericalConverter(Float.class, Float::parseFloat)
    );

    private final Field field;
    private final SettingsManager settingsManager;
    private final Class<T> type;
    private final T defaultValue;
    private final List<String> categories;
    private final List<String> options;
    private final boolean strict;
    private final String scarpetApp;
    private final List<Validator<T>> validators = new ArrayList<>();
    private final FromStringConverter<T> converter;

    @SuppressWarnings("unchecked")
        // The field determines T.
    ParsedRule(Field field, Rule annotation, SettingsManager settingsManager) {
        this.field = field;
        this.settingsManager = settingsManager;
        this.type = (Class<T>) ClassUtils.primitiveToWrapper(field.getType());
        this.defaultValue = this.value();
        this.categories = List.of(annotation.categories());
        this.scarpetApp = annotation.appSource();
        this.options = this.ruleOptions(annotation);
        this.strict = annotation.strict() && !this.options.isEmpty();
        this.converter = this.type.isEnum() ? this::parseEnum : (FromStringConverter<T>) CONVERTERS.get(this.type);
        if (this.converter == null) {
            throw new UnsupportedOperationException("Unsupported type for rule " + this.name() + ": " + this.type);
        }

        for (Class<? extends Validator> validator : annotation.validators()) {
            this.validators.add(this.instantiateValidator(validator));
        }
        if (this.categories.contains(RuleCategory.COMMAND)) {
            this.validators.add(new Validator<>() {
                @Override
                public T validate(CommandSourceStack source, CarpetRule<T> rule, T value, String input) {
                    if (source != null) {
                        CommandHelper.notifyPlayersCommandsChanged(source.getServer());
                    }
                    return value;
                }

                @Override
                public String description() {
                    return "It has an accompanying command";
                }
            });
            if (this.type == String.class) {
                this.validators.add(this.instantiateValidator(Validators.CommandLevel.class));
            }
        }
    }

    private List<String> ruleOptions(Rule annotation) {
        if (annotation.options().length > 0) {
            return List.of(annotation.options());
        }
        if (this.type == Boolean.class) {
            return List.of("true", "false");
        }
        if (this.type == String.class && this.categories.contains(RuleCategory.COMMAND)) {
            return Validators.CommandLevel.OPTIONS;
        }
        if (this.type.isEnum()) {
            return Arrays.stream(this.type.getEnumConstants()).map(RuleHelper::toRuleString).toList();
        }
        return List.of();
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // Called only for an enum field.
    private T parseEnum(String input) throws InvalidRuleValueException {
        try {
            return (T) Enum.valueOf((Class<? extends Enum>) this.type, input.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidRuleValueException("Valid values for this rule are: " + this.options);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // Validator classes come from the rule annotation.
    private Validator<T> instantiateValidator(Class<? extends Validator> type) {
        try {
            Constructor<? extends Validator> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException(e);
        }
    }

    @Override
    public void set(CommandSourceStack source, String value) throws InvalidRuleValueException {
        this.set(source, this.converter.convert(value), value);
    }

    @Override
    public void set(CommandSourceStack source, T value) throws InvalidRuleValueException {
        this.set(source, value, RuleHelper.toRuleString(value));
    }

    private void set(CommandSourceStack source, T value, String input) throws InvalidRuleValueException {
        if (this.strict && !this.options.contains(input)) {
            Messenger.m(source, "r Valid options: " + this.options);
            Messenger.m(source, "r Wrong value for " + this.name() + ": " + input);
            throw new InvalidRuleValueException();
        }
        for (Validator<T> validator : this.validators) {
            value = validator.validate(source, this, value, input);
            if (value == null) {
                if (source != null) {
                    validator.notifyFailure(source, this, input);
                }
                throw new InvalidRuleValueException();
            }
        }
        if (!value.equals(this.value()) || source == null) {
            try {
                this.field.set(null, value);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Couldn't access field for rule: " + this.name(), e);
            }
            if (source != null) {
                this.settingsManager.notifyRuleChanged(source, this, input);
            }
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ParsedRule<?> rule && this.name().equals(rule.name());
    }

    @Override
    public int hashCode() {
        return this.name().hashCode();
    }

    @Override
    public String toString() {
        return this.name() + ": " + RuleHelper.toRuleString(this.value());
    }

    @Override
    public String name() {
        return this.field.getName();
    }

    @Override
    public List<Component> extraInfo() {
        return this.extraInfo(null);
    }

    List<Component> extraInfo(CommandSourceStack source) {
        String prefix = TranslationKeys.RULE_EXTRA_PREFIX_PATTERN.formatted(this.settingsManager.identifier(), this.name());
        List<Component> lines = new ArrayList<>();
        for (int index = 0; ; index++) {
            String key = prefix + index;
            String translation = Translations.tr(source, key);
            if (translation.equals(key)) {
                return lines;
            }
            lines.add(Messenger.c("g " + translation));
        }
    }

    List<String> additionalNotes() {
        List<String> notes = new ArrayList<>();
        for (Validator<T> validator : this.validators) {
            String description = validator.description();
            if (description != null) {
                notes.add(description);
            }
        }
        if (this.canBeToggledClientSide()) {
            notes.add("Its a client command so can be issued and potentially be effective when connecting to non-carpet/vanilla servers. "
                    + "In these situations (on vanilla servers) it will only affect the executing player, so each player needs to type it"
                    + " separately for the desired effect");
        }
        if (!this.scarpetApp.isEmpty()) {
            notes.add("It controls an accompanying Scarpet App");
        }
        return notes;
    }

    String scarpetApp() {
        return this.scarpetApp;
    }

    @Override
    public Collection<String> categories() {
        return this.categories;
    }

    @Override
    public Collection<String> suggestions() {
        return this.options;
    }

    @Override
    public SettingsManager settingsManager() {
        return this.settingsManager;
    }

    @Override
    public T value() {
        try {
            return this.type.cast(this.field.get(null));
        } catch (IllegalAccessException e) {
            throw new IllegalArgumentException("Couldn't access field for rule: " + this.name(), e);
        }
    }

    @Override
    public boolean canBeToggledClientSide() {
        return this.categories.contains(RuleCategory.CLIENT);
    }

    @Override
    public Class<T> type() {
        return this.type;
    }

    @Override
    public T defaultValue() {
        return this.defaultValue;
    }

    @Override
    public boolean strict() {
        return this.strict;
    }

    private static <T> Map.Entry<Class<T>, FromStringConverter<T>> numericalConverter(Class<T> type, Function<String, T> parse) {
        return Map.entry(type, value -> {
            try {
                return parse.apply(value);
            } catch (NumberFormatException e) {
                throw new InvalidRuleValueException("Invalid number for rule");
            }
        });
    }

    @FunctionalInterface
    private interface FromStringConverter<T> {
        T convert(String value) throws InvalidRuleValueException;
    }
}
