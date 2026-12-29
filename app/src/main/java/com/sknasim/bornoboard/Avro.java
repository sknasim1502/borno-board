package com.sknasim.bornoboard;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Avro Phonetic (English letters to Bangla). Java port of jsAvroPhonetic
 * by Rifat Nabi, (C) OmicronLab, Mozilla Public License 1.1.
 * See assets/AVRO_LICENSE.txt.
 */
final class Avro {
    private static final class Match { boolean suffix, negative; String scope, value; }
    private static final class Rule { String replace; final List<Match> matches = new ArrayList<>(); }
    private static final class Pattern { String find, replace; final List<Rule> rules = new ArrayList<>(); }

    private final List<Pattern> patterns = new ArrayList<>();
    private String vowels = "", consonants = "", caseSensitive = "";

    Avro(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        Pattern p = null;
        Rule rule = null;
        for (String line; (line = r.readLine()) != null; ) {
            String[] f = line.split("\t", -1);
            switch (f[0]) {
                case "V": vowels = f[1]; break;
                case "C": consonants = f[1]; break;
                case "S": caseSensitive = f[1]; break;
                case "P": p = new Pattern(); p.find = f[1]; p.replace = f[2]; patterns.add(p); break;
                case "R": rule = new Rule(); rule.replace = f[1]; p.rules.add(rule); break;
                case "M": {
                    Match m = new Match();
                    m.suffix = f[1].equals("suffix");
                    m.negative = f[2].startsWith("!");
                    m.scope = m.negative ? f[2].substring(1) : f[2];
                    m.value = f[3];
                    rule.matches.add(m);
                    break;
                }
                default: break;
            }
        }
    }

    private boolean isVowel(char c) { return vowels.indexOf(Character.toLowerCase(c)) >= 0; }
    private boolean isConsonant(char c) { return consonants.indexOf(Character.toLowerCase(c)) >= 0; }

    String parse(String input) {
        StringBuilder fixed = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            fixed.append(caseSensitive.indexOf(Character.toLowerCase(c)) >= 0 ? c : Character.toLowerCase(c));
        }
        String s = fixed.toString();
        StringBuilder out = new StringBuilder();
        int cur = 0;
        next:
        while (cur < s.length()) {
            for (Pattern p : patterns) {
                if (!s.startsWith(p.find, cur)) continue;
                int end = cur + p.find.length();
                String result = p.replace;
                for (Rule rule : p.rules) {
                    if (applies(rule, s, cur, end)) { result = rule.replace; break; }
                }
                out.append(result);
                cur = end;
                continue next;
            }
            out.append(s.charAt(cur++));
        }
        return out.toString();
    }

    private boolean applies(Rule rule, String s, int start, int end) {
        for (Match m : rule.matches) {
            int chk = m.suffix ? end : start - 1;
            boolean inside = chk >= 0 && chk < s.length();
            boolean ok;
            switch (m.scope) {
                case "punctuation":
                    ok = !inside || !(isVowel(s.charAt(chk)) || isConsonant(s.charAt(chk)));
                    break;
                case "vowel":
                    ok = inside && isVowel(s.charAt(chk));
                    break;
                case "consonant":
                    ok = inside && isConsonant(s.charAt(chk));
                    break;
                case "exact": {
                    int from = m.suffix ? end : start - m.value.length();
                    int to = m.suffix ? end + m.value.length() : start;
                    // "to < length" (not <=) matches the original library.
                    ok = from >= 0 && to < s.length() && s.substring(from, to).equals(m.value);
                    break;
                }
                default:
                    ok = !m.negative;
            }
            if (ok == m.negative) return false;
        }
        return true;
    }
}
