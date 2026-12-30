package com.muhurdar.agent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * A method of the services that the unit and integration tests do not cover completely.
 *
 * @param method with the lambdas in it
 * @param line where the uncovered part begins, as far as JaCoCo tells
 */
record CoverageGap(String type, String method, int line, int branches, int lines) {

  private static final String PACKAGE = "com/muhurdar/service";

  /** The deliberate faults are no part of the application. */
  private static final String FAULTS = "FaultLab";

  /** The gaps in an XML report of JaCoCo, the ones with the most missed branches first. */
  static List<CoverageGap> read(Path report) {
    Element root;
    try {
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      // The report names a DTD that is not next to it.
      factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
      root = factory.newDocumentBuilder().parse(report.toFile()).getDocumentElement();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (ParserConfigurationException | SAXException e) {
      throw new IllegalArgumentException("Not a report of JaCoCo: " + report, e);
    }
    Map<String, CoverageGap> gaps = new LinkedHashMap<>();
    for (Element service : elements(root, "package")) {
      if (!PACKAGE.equals(service.getAttribute("name"))) {
        continue;
      }
      for (Element type : elements(service, "class")) {
        String name = type.getAttribute("name").substring(PACKAGE.length() + 1);
        if (!name.equals(FAULTS) && !name.startsWith(FAULTS + "$")) {
          for (Element method : elements(type, "method")) {
            add(gaps, name, method);
          }
        }
      }
    }
    return gaps.values().stream()
        .sorted(
            Comparator.comparingInt(CoverageGap::branches)
                .thenComparingInt(CoverageGap::lines)
                .reversed()
                .thenComparing(CoverageGap::type)
                .thenComparing(CoverageGap::method))
        .toList();
  }

  private static void add(Map<String, CoverageGap> gaps, String type, Element method) {
    int branches = missed(method, "BRANCH");
    int lines = missed(method, "LINE");
    if (branches + lines == 0) {
      return;
    }
    String name = method.getAttribute("name").replaceFirst("^lambda\\$(\\w+)\\$\\d+$", "$1");
    int line = Integer.parseInt(method.getAttribute("line"));
    gaps.merge(
        type + "." + name,
        new CoverageGap(type.replace('$', '.'), name, line, branches, lines),
        (a, b) ->
            new CoverageGap(
                a.type(),
                a.method(),
                Math.min(a.line(), b.line()),
                a.branches() + b.branches(),
                a.lines() + b.lines()));
  }

  private static int missed(Element method, String kind) {
    return elements(method, "counter").stream()
        .filter(counter -> kind.equals(counter.getAttribute("type")))
        .mapToInt(counter -> Integer.parseInt(counter.getAttribute("missed")))
        .sum();
  }

  private static List<Element> elements(Element parent, String name) {
    NodeList children = parent.getChildNodes();
    List<Element> found = new ArrayList<>();
    IntStream.range(0, children.getLength())
        .mapToObj(children::item)
        .filter(child -> name.equals(child.getNodeName()))
        .forEach(child -> found.add((Element) child));
    return found;
  }
}
