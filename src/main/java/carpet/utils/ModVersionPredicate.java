package carpet.utils;

import org.apache.maven.artifact.versioning.ArtifactVersion;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small replacement for Fabric Loader's {@code VersionPredicate}, used by scarpet's
 * {@code requires} checks. Supports the common Fabric predicate syntax:
 * {@code >=1.2}, {@code >1.2}, {@code <=1.2}, {@code <1.2}, {@code =1.2}, {@code ~1.2.3},
 * {@code ^1.2.3}, wildcards ({@code 1.2.x}, {@code 1.*}), space-separated AND and
 * {@code ||} for OR.
 */
public final class ModVersionPredicate
{
    private static final Pattern VERSION = Pattern.compile("(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?");

    private final List<List<Term>> alternatives;

    private ModVersionPredicate(List<List<Term>> alternatives)
    {
        this.alternatives = alternatives;
    }

    public static ModVersionPredicate parse(String spec)
    {
        if (spec == null || spec.isBlank())
        {
            return new ModVersionPredicate(List.of(List.of()));
        }
        List<List<Term>> alternatives = new ArrayList<>();
        for (String alternative : spec.split("\\|\\|"))
        {
            List<Term> terms = new ArrayList<>();
            for (String raw : alternative.replace("&", " ").trim().split("\\s+"))
            {
                if (!raw.isEmpty())
                {
                    terms.add(Term.parse(raw));
                }
            }
            alternatives.add(terms);
        }
        return new ModVersionPredicate(alternatives);
    }

    public boolean test(ArtifactVersion version)
    {
        for (List<Term> terms : alternatives)
        {
            boolean matches = true;
            for (Term term : terms)
            {
                if (!term.test(version))
                {
                    matches = false;
                    break;
                }
            }
            if (matches)
            {
                return true;
            }
        }
        return false;
    }

    private record Term(String operator, int[] base, boolean wildcard)
    {
        private static Term parse(String raw)
        {
            String operator = "";
            String value = raw;
            for (String candidate : new String[]{">=", "<=", "==", ">", "<", "=", "~", "^"})
            {
                if (raw.startsWith(candidate))
                {
                    operator = candidate;
                    value = raw.substring(candidate.length());
                    break;
                }
            }
            boolean wildcard = value.toLowerCase(Locale.ROOT).contains("x") || value.contains("*");
            value = value.replaceAll("[xX*]", "0");
            Matcher matcher = VERSION.matcher(value);
            if (!matcher.find())
            {
                throw new IllegalArgumentException("Invalid version predicate: " + raw);
            }
            int[] base = new int[]{
                    Integer.parseInt(matcher.group(1)),
                    matcher.group(2) == null ? 0 : Integer.parseInt(matcher.group(2)),
                    matcher.group(3) == null ? 0 : Integer.parseInt(matcher.group(3))
            };
            return new Term(operator, base, wildcard);
        }

        private boolean test(ArtifactVersion version)
        {
            int[] actual = new int[]{version.getMajorVersion(), version.getMinorVersion(), version.getIncrementalVersion()};
            return switch (operator)
            {
                case ">=" -> compare(actual, base) >= 0;
                case ">" -> compare(actual, base) > 0;
                case "<=" -> compare(actual, base) <= 0;
                case "<" -> compare(actual, base) < 0;
                case "=", "==" -> compare(actual, base) == 0;
                case "~" -> compare(actual, base) >= 0 && compare(actual, upper(false)) < 0;
                case "^" -> compare(actual, base) >= 0 && compare(actual, upper(true)) < 0;
                default -> wildcard ? wildcardMatch(actual) : compare(actual, base) == 0;
            };
        }

        private boolean wildcardMatch(int[] actual)
        {
            // "1.2.x" -> >=1.2.0 <1.3.0; "1.x" -> >=1.0.0 <2.0.0
            int significant = base[2] == 0 && base[1] != 0 ? 2 : (base[2] == 0 ? 1 : 3);
            return compare(actual, base) >= 0 && compare(actual, upper(significant == 1)) < 0;
        }

        private int[] upper(boolean caret)
        {
            if (caret)
            {
                if (base[0] > 0)
                {
                    return new int[]{base[0] + 1, 0, 0};
                }
                if (base[1] > 0)
                {
                    return new int[]{0, base[1] + 1, 0};
                }
                return new int[]{0, 0, base[2] + 1};
            }
            // ~: bump minor if a minor was specified, otherwise major
            if (base[1] != 0 || base[2] != 0)
            {
                return new int[]{base[0], base[1] + 1, 0};
            }
            return new int[]{base[0] + 1, 0, 0};
        }

        private static int compare(int[] left, int[] right)
        {
            for (int i = 0; i < 3; i++)
            {
                int result = Integer.compare(left[i], right[i]);
                if (result != 0)
                {
                    return result;
                }
            }
            return 0;
        }
    }
}
