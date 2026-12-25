package io.github.pedromalex.ledger.domain;

/**
 * A Brazilian taxpayer document: a CPF (11 digits, people) or a CNPJ (14 digits, companies), with
 * valid check digits.
 *
 * <p>It is personal data (threat T9), so {@link #toString()} shows only the last two digits. Code
 * that really needs the full number, such as the persistence adapter, asks for {@link #digits()}
 * explicitly.
 */
public final class TaxId {

    private static final int CPF_LENGTH = 11;
    private static final int CNPJ_LENGTH = 14;
    // The longest accepted input is a punctuated CNPJ, "11.222.333/0001-81".
    private static final int MAX_INPUT_LENGTH = 18;

    private static final int[] CNPJ_FIRST_WEIGHTS = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int[] CNPJ_SECOND_WEIGHTS = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};

    private final String digits;

    private TaxId(String digits) {
        this.digits = digits;
    }

    /** Accepts the digits alone or with the usual punctuation ({@code .}, {@code -}, {@code /}). */
    public static TaxId of(String input) {
        if (input == null || input.length() > MAX_INPUT_LENGTH) {
            throw new InvalidTaxIdException();
        }
        String digits = stripPunctuation(input);
        if (!isValidCpf(digits) && !isValidCnpj(digits)) {
            throw new InvalidTaxIdException();
        }
        return new TaxId(digits);
    }

    /** The full document. Never log it nor put it in an exception. */
    public String digits() {
        return digits;
    }

    public boolean isCpf() {
        return digits.length() == CPF_LENGTH;
    }

    @Override
    public String toString() {
        String lastTwo = digits.substring(digits.length() - 2);
        return isCpf() ? "***.***.***-" + lastTwo : "**.***.***/****-" + lastTwo;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof TaxId that && digits.equals(that.digits);
    }

    @Override
    public int hashCode() {
        return digits.hashCode();
    }

    private static String stripPunctuation(String input) {
        StringBuilder digits = new StringBuilder(input.length());
        for (char c : input.toCharArray()) {
            if (c != '.' && c != '-' && c != '/') {
                digits.append(c);
            }
        }
        return digits.toString();
    }

    private static boolean isValidCpf(String digits) {
        if (!isDigitsOfLength(digits, CPF_LENGTH) || allSame(digits)) {
            return false;
        }
        return cpfCheckDigit(digits, 9) == digitAt(digits, 9)
                && cpfCheckDigit(digits, 10) == digitAt(digits, 10);
    }

    // The CPF check digit at position n weighs the n digits before it from n + 1 down to 2.
    private static int cpfCheckDigit(String digits, int position) {
        int sum = 0;
        for (int i = 0; i < position; i++) {
            sum += digitAt(digits, i) * (position + 1 - i);
        }
        int remainder = (sum * 10) % 11;
        return remainder == 10 ? 0 : remainder;
    }

    private static boolean isValidCnpj(String digits) {
        if (!isDigitsOfLength(digits, CNPJ_LENGTH) || allSame(digits)) {
            return false;
        }
        return cnpjCheckDigit(digits, CNPJ_FIRST_WEIGHTS) == digitAt(digits, 12)
                && cnpjCheckDigit(digits, CNPJ_SECOND_WEIGHTS) == digitAt(digits, 13);
    }

    private static int cnpjCheckDigit(String digits, int[] weights) {
        int sum = 0;
        for (int i = 0; i < weights.length; i++) {
            sum += digitAt(digits, i) * weights[i];
        }
        int remainder = sum % 11;
        return remainder < 2 ? 0 : 11 - remainder;
    }

    private static boolean isDigitsOfLength(String value, int length) {
        if (value.length() != length) {
            return false;
        }
        for (char c : value.toCharArray()) {
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    // Repeated digits such as 111.111.111-11 pass the arithmetic but are not issued documents.
    private static boolean allSame(String digits) {
        return digits.chars().allMatch(c -> c == digits.charAt(0));
    }

    private static int digitAt(String digits, int index) {
        return digits.charAt(index) - '0';
    }
}
