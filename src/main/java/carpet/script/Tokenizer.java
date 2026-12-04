package carpet.script;

import carpet.script.exception.ExpressionException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Expression tokenizer that allows to iterate over a {@link String}
 * expression token by token. Blank characters will be skipped.
 */
public class Tokenizer {
    /**
     * What character to use for decimal separators.
     */
    private static final char decimalSeparator = '.';
    /**
     * What character to use for minus sign (negative values).
     */
    private static final char minusSign = '-';
    /**
     * Actual position in expression string.
     */
    private int pos = 0;
    private int lineno = 0;
    private int linepos = 0;
    private final boolean comments;
    private final boolean newLinesMarkers;
    /**
     * The original input expression.
     */
    private final String input;
    /**
     * The previous token or <code>null</code> if none.
     */
    private Token previousToken;

    private final Expression expression;
    private final Context context;

    Tokenizer(Context c, Expression expr, String input, boolean allowComments, boolean allowNewLineMakers) {
        this.input = input;
        this.expression = expr;
        this.context = c;
        this.comments = allowComments;
        this.newLinesMarkers = allowNewLineMakers;
    }

    public static Tokenizer simple(String input) {
        return new Tokenizer(null, null, input, false, false);
    }

    public static List<Token> postProcess(List<Token> originalTokens) {
        List<Token> cleanedTokens = new ArrayList<>();
        Token last = null;
        for (int i = originalTokens.size() - 1; i >= 0; i--) {
            Token current = originalTokens.get(i);
            if (current.type == Token.TokenType.MARKER && current.surface.startsWith("//")) {
                continue;
            }
            // skipping comments
            if (!isSemicolon(current)
                    || (last != null && last.type != Token.TokenType.CLOSE_PAREN && last.type != Token.TokenType.COMMA && !isSemicolon(last))) {
                if (isSemicolon(current)) {
                    current.surface = ";";
                    current.type = Token.TokenType.OPERATOR;
                }
                if (current.type == Token.TokenType.MARKER) {
                    // dealing with tokens in reversed order
                    if ("{".equals(current.surface)) {
                        cleanedTokens.add(current.morphedInto(Token.TokenType.OPEN_PAREN, "("));
                        current.morph(Token.TokenType.FUNCTION, "m");
                    } else if ("[".equals(current.surface)) {
                        cleanedTokens.add(current.morphedInto(Token.TokenType.OPEN_PAREN, "("));
                        current.morph(Token.TokenType.FUNCTION, "l");
                    } else if ("}".equals(current.surface) || "]".equals(current.surface)) {
                        current.morph(Token.TokenType.CLOSE_PAREN, ")");
                    }
                }
                cleanedTokens.add(current);
            }
            if (!(current.type == Token.TokenType.MARKER && current.surface.equals("$"))) {
                last = current;
            }
        }
        Collections.reverse(cleanedTokens);
        return cleanedTokens;
    }

    public List<Token> parseTokens() {
        List<Token> tokens = new ArrayList<>();
        while (this.hasNext()) {
            tokens.add(this.next());
        }
        return tokens;
    }

    public boolean hasNext() {
        return (this.pos < this.input.length());
    }

    /**
     * Peek at the next character, without advancing the iterator.
     *
     * @return The next character or character 0, if at end of string.
     */
    private char peekNextChar() {
        return (this.pos < (this.input.length() - 1)) ? this.input.charAt(this.pos + 1) : 0;
    }

    private boolean isHexDigit(char ch) {
        return ch == 'x' || ch == 'X' || (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f')
                || (ch >= 'A' && ch <= 'F');
    }

    private static boolean isSemicolon(Token tok) {
        return (tok.type == Token.TokenType.OPERATOR && tok.surface.equals(";"))
                || (tok.type == Token.TokenType.UNARY_OPERATOR && tok.surface.equals(";u"));
    }

    public Token next() {
        Token token = new Token();

        if (this.pos >= this.input.length()) {
            return this.previousToken = null;
        }
        char ch = this.input.charAt(this.pos);
        while (Character.isWhitespace(ch) && this.pos < this.input.length()) {
            this.linepos++;
            if (ch == '\n') {
                this.lineno++;
                this.linepos = 0;
            }
            ch = this.input.charAt(++this.pos);
        }
        token.pos = this.pos;
        token.lineno = this.lineno;
        token.linepos = this.linepos;

        boolean isHex = false;

        if (Character.isDigit(ch)) // || (ch == decimalSeparator && Character.isDigit(peekNextChar())))
        // decided to no support this notation to favour element access via . operator
        {
            if (ch == '0' && (this.peekNextChar() == 'x' || this.peekNextChar() == 'X')) {
                isHex = true;
            }
            while ((isHex
                    && this.isHexDigit(
                    ch))
                    || (Character.isDigit(ch) || ch == decimalSeparator || ch == 'e' || ch == 'E'
                    || (ch == minusSign && token.length() > 0
                    && ('e' == token.charAt(token.length() - 1)
                    || 'E' == token.charAt(token.length() - 1)))
                    || (ch == '+' && token.length() > 0
                    && ('e' == token.charAt(token.length() - 1)
                    || 'E' == token.charAt(token.length() - 1))))
                    && (this.pos < this.input.length())) {
                token.append(this.input.charAt(this.pos++));
                this.linepos++;
                ch = this.pos == this.input.length() ? 0 : this.input.charAt(this.pos);
            }
            token.type = isHex ? Token.TokenType.HEX_LITERAL : Token.TokenType.LITERAL;
        } else if (ch == '\'') {
            this.pos++;
            this.linepos++;
            token.type = Token.TokenType.STRINGPARAM;
            if (this.pos == this.input.length() && this.expression != null && this.context != null) {
                throw new ExpressionException(this.context, this.expression, token, "Program truncated");
            }
            ch = this.input.charAt(this.pos);
            while (ch != '\'') {
                if (ch == '\\') {
                    char nextChar = this.peekNextChar();
                    if (nextChar == 'n') {
                        token.append('\n');
                    } else if (nextChar == 't') {
                        //throw new ExpressionException(context, this.expression, token,
                        //        "Tab character is not supported");
                        token.append('\t');
                    } else if (nextChar == 'r') {
                        throw new ExpressionException(this.context, this.expression, token,
                                "Carriage return character is not supported");
                        //token.append('\r');
                    } else if (nextChar == '\\' || nextChar == '\'') {
                        token.append(nextChar);
                    } else {
                        this.pos--;
                        this.linepos--;
                    }
                    this.pos += 2;
                    this.linepos += 2;
                    if (this.pos == this.input.length() && this.expression != null && this.context != null) {
                        throw new ExpressionException(this.context, this.expression, token, "Program truncated");
                    }
                } else {
                    token.append(this.input.charAt(this.pos++));
                    this.linepos++;
                    if (ch == '\n') {
                        this.lineno++;
                        this.linepos = 0;
                    }
                    if (this.pos == this.input.length() && this.expression != null && this.context != null) {
                        throw new ExpressionException(this.context, this.expression, token, "Program truncated");
                    }
                }
                ch = this.input.charAt(this.pos);
            }
            this.pos++;
            this.linepos++;
            token.disguiseAs("'" + token.surface + "'", null);

        } else if (Character.isLetter(ch) || "_".indexOf(ch) >= 0) {
            while ((Character.isLetter(ch) || Character.isDigit(ch) || "_".indexOf(ch) >= 0
                    || token.length() == 0 && "_".indexOf(ch) >= 0) && (this.pos < this.input.length())) {
                token.append(this.input.charAt(this.pos++));
                this.linepos++;
                ch = this.pos == this.input.length() ? 0 : this.input.charAt(this.pos);
            }
            // Remove optional white spaces after function or variable name
            if (Character.isWhitespace(ch)) {
                while (Character.isWhitespace(ch) && this.pos < this.input.length()) {
                    ch = this.input.charAt(this.pos++);
                    this.linepos++;
                    if (ch == '\n') {
                        this.lineno++;
                        this.linepos = 0;
                    }
                }
                this.pos--;
                this.linepos--;
            }
            token.type = ch == '(' ? Token.TokenType.FUNCTION : Token.TokenType.VARIABLE;
        } else if (ch == '(' || ch == ')' || ch == ',' ||
                ch == '{' || ch == '}' || ch == '[' || ch == ']') {
            if (ch == '(') {
                token.type = Token.TokenType.OPEN_PAREN;
            } else if (ch == ')') {
                token.type = Token.TokenType.CLOSE_PAREN;
            } else if (ch == ',') {
                token.type = Token.TokenType.COMMA;
                token.disguiseAs(", ", null);
            } else {
                token.type = Token.TokenType.MARKER;
            }
            token.append(ch);
            this.pos++;
            this.linepos++;

            if (this.expression != null && this.context != null && this.previousToken != null &&
                    this.previousToken.type == Token.TokenType.OPERATOR &&
                    (ch == ')' || ch == ',' || ch == ']' || ch == '}') &&
                    !this.previousToken.surface.equalsIgnoreCase(";")
            ) {
                throw new ExpressionException(this.context, this.expression, this.previousToken,
                        "Can't have operator " + this.previousToken.surface + " at the end of a subexpression");
            }
        } else {
            String greedyMatch = "";
            int initialPos = this.pos;
            int initialLinePos = this.linepos;
            ch = this.input.charAt(this.pos);
            int validOperatorSeenUntil = -1;
            while (!Character.isLetter(ch) && !Character.isDigit(ch) && "_".indexOf(ch) < 0
                    && !Character.isWhitespace(ch) && ch != '(' && ch != ')' && ch != ','
                    && (this.pos < this.input.length())) {
                greedyMatch += ch;
                if (this.comments && "//".equals(greedyMatch)) {

                    while (ch != '\n' && this.pos < this.input.length()) {
                        ch = this.input.charAt(this.pos++);
                        this.linepos++;
                        greedyMatch += ch;
                    }
                    if (ch == '\n') {
                        this.lineno++;
                        this.linepos = 0;
                    }
                    token.append(greedyMatch);
                    token.type = Token.TokenType.MARKER;
                    return token; // skipping setting previous
                }
                this.pos++;
                this.linepos++;
                if (Expression.none.isAnOperator(greedyMatch)) {
                    validOperatorSeenUntil = this.pos;
                }
                ch = this.pos == this.input.length() ? 0 : this.input.charAt(this.pos);
            }
            if (this.newLinesMarkers && "$".equals(greedyMatch)) {
                this.lineno++;
                this.linepos = 0;
                token.type = Token.TokenType.MARKER;
                token.append('$');
                return token; // skipping previous token lookback
            }
            if (validOperatorSeenUntil != -1) {
                token.append(this.input.substring(initialPos, validOperatorSeenUntil));
                this.pos = validOperatorSeenUntil;
                this.linepos = initialLinePos + validOperatorSeenUntil - initialPos;
            } else {
                token.append(greedyMatch);
            }

            if (this.previousToken == null || this.previousToken.type == Token.TokenType.OPERATOR
                    || this.previousToken.type == Token.TokenType.OPEN_PAREN || this.previousToken.type == Token.TokenType.COMMA
                    || (this.previousToken.type == Token.TokenType.MARKER && (this.previousToken.surface.equals("{") || this.previousToken.surface.equals("[")))
            ) {
                token.disguiseAs(token.surface, null);
                token.surface += "u";
                token.type = Token.TokenType.UNARY_OPERATOR;
            } else {
                token.type = Token.TokenType.OPERATOR;
                token.disguiseAs(token.surface.equals(";") ? (token.surface + " ") : (" " + token.surface + " "), null);

            }
        }
        if (this.expression != null && this.context != null && this.previousToken != null &&
                (
                        token.type == Token.TokenType.LITERAL ||
                                token.type == Token.TokenType.HEX_LITERAL ||
                                token.type == Token.TokenType.VARIABLE ||
                                token.type == Token.TokenType.STRINGPARAM ||
                                (token.type == Token.TokenType.MARKER && (this.previousToken.surface.equalsIgnoreCase("{") || this.previousToken.surface.equalsIgnoreCase("["))) ||
                                token.type == Token.TokenType.FUNCTION
                ) && (
                this.previousToken.type == Token.TokenType.VARIABLE ||
                        this.previousToken.type == Token.TokenType.FUNCTION ||
                        this.previousToken.type == Token.TokenType.LITERAL ||
                        this.previousToken.type == Token.TokenType.CLOSE_PAREN ||
                        (this.previousToken.type == Token.TokenType.MARKER && (this.previousToken.surface.equalsIgnoreCase("}") || this.previousToken.surface.equalsIgnoreCase("]"))) ||
                        this.previousToken.type == Token.TokenType.HEX_LITERAL ||
                        this.previousToken.type == Token.TokenType.STRINGPARAM
        )
        ) {
            throw new ExpressionException(this.context, this.expression, this.previousToken, "'" + token.surface + "' is not allowed after '" + this.previousToken.surface + "'");
        }
        return this.previousToken = token;
    }
}
