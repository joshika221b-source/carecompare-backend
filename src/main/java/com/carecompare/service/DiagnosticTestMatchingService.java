package com.carecompare.service;

import com.carecompare.entity.DiagnosticTest;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class DiagnosticTestMatchingService {
  public record Match(long testId, String testName, String matchedText, double confidence) {}

  public record Result(
      List<Match> matchedTests, List<List<Match>> ambiguousMatches, List<String> unmatchedTerms) {
    public boolean incomplete() {
      return !ambiguousMatches.isEmpty() || !unmatchedTerms.isEmpty();
    }
  }

  private final Catalog catalog;

  public DiagnosticTestMatchingService(Catalog catalog) {
    this.catalog = catalog;
  }

  public static String normalize(String s) {
    return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC)
        .toLowerCase(Locale.ROOT)
        .replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ")
        .strip();
  }

  private void add(
      Map<String, Map<Long, Match>> dict, DiagnosticTest t, String alias, double score) {
    String k = normalize(alias);
    if (!k.isBlank())
      dict.computeIfAbsent(k, x -> new LinkedHashMap<>())
          .putIfAbsent(t.id, new Match(t.id, t.name, alias, score));
  }

  public Result match(String input) {
    Map<String, Map<Long, Match>> dict = new HashMap<>();
    for (var t : catalog.search("")) {
      add(dict, t, t.name, 1);
      for (String a : t.aliases) add(dict, t, a, .95);
      if (t.name.startsWith("Thyroid"))
        for (String a : List.of("thyroid", "தைராய்டு", "thyroid test")) add(dict, t, a, .5);
      if (t.name.endsWith("Blood Glucose"))
        for (String a :
            List.of("blood sugar", "sugar", "சர்க்கரை", "sakkarai", "sarkarai", "ரத்த சர்க்கரை"))
          add(dict, t, a, .5);
      if (t.name.equals("Complete Blood Count"))
        for (String a : List.of("முழு இரத்த எண்ணிக்கை", "சிபிசி", "c b c")) add(dict, t, a, .9);
    }
    int max = dict.keySet().stream().mapToInt(k -> k.split(" ").length).max().orElse(1);
    String[] words = normalize(input).split(" ");
    Map<Long, Match> matches = new LinkedHashMap<>();
    Set<List<Match>> ambiguous = new LinkedHashSet<>();
    boolean unknown = false;
    for (int i = 0; i < words.length; ) {
      int end = Math.min(i + max, words.length);
      while (end > i) {
        var hit = dict.get(String.join(" ", Arrays.copyOfRange(words, i, end)));
        if (hit != null) {
          if (hit.size() > 1) ambiguous.add(List.copyOf(hit.values()));
          else matches.putAll(hit);
          break;
        }
        end--;
      }
      if (end == i) {
        if (!Set.of("", "and", "test", "tests", "or", "மற்றும்", "பரிசோதனை").contains(words[i]))
          unknown = true;
        i++;
      } else i = end;
    }
    return new Result(
        List.copyOf(matches.values()),
        List.copyOf(ambiguous),
        unknown ? List.of("Unrecognized content withheld") : List.of());
  }
}
