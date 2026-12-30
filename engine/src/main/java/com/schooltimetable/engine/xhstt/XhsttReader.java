package com.schooltimetable.engine.xhstt;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Reads an XHSTT archive limited to the constructs the SpainSchool instance uses. The input is
 * untrusted: DTDs are refused, sizes are bounded and anything not understood is rejected rather
 * than ignored.
 */
public final class XhsttReader {

  private static final int MAX_BYTES = 10 * 1024 * 1024;
  private static final int MAX_TIMES = 1_000;
  private static final int MAX_DURATION = 1_000;
  private static final int MAX_ENTITIES = 10_000;
  private static final int MAX_WORK = 100_000;
  private static final int MAX_POINTS = 100_000;

  private long work;

  private XhsttReader() {}

  /**
   * Reads one archive.
   *
   * @throws XhsttFormatException when the document is rejected
   */
  public static XhsttArchive read(InputStream in) {
    return new XhsttReader().archive(parse(in));
  }

  private static Element parse(InputStream in) {
    try {
      byte[] bytes = in.readNBytes(MAX_BYTES + 1);
      if (bytes.length > MAX_BYTES) {
        throw new XhsttFormatException("Document larger than " + MAX_BYTES + " bytes");
      }
      DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
      factory.setAttribute("jdk.xml.maxElementDepth", "32");
      factory.setXIncludeAware(false);
      factory.setExpandEntityReferences(false);
      DocumentBuilder builder = factory.newDocumentBuilder();
      // The default handler keeps the parser from printing to stderr; fatal errors still throw.
      builder.setErrorHandler(new DefaultHandler());
      return builder.parse(new ByteArrayInputStream(bytes)).getDocumentElement();
    } catch (SAXException e) {
      throw new XhsttFormatException("Invalid XML: " + e.getMessage(), e);
    } catch (ParserConfigurationException e) {
      throw new IllegalStateException(e);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private XhsttArchive archive(Element root) {
    if (!root.getTagName().equals("HighSchoolTimetableArchive")) {
      throw new XhsttFormatException(
          "Expected <HighSchoolTimetableArchive> but the root is " + describe(root));
    }
    only(root, "MetaData", "Instances", "SolutionGroups");
    Map<String, XhsttInstance> instances = new LinkedHashMap<>();
    for (Element element : list(child(root, "Instances"), "Instance", MAX_ENTITIES)) {
      XhsttInstance instance = instance(element);
      putNew(instances, instance.id(), instance, element);
    }
    List<XhsttArchive.SolutionGroup> groups = new ArrayList<>();
    for (Element wrapper : children(root, "SolutionGroups")) {
      for (Element group : list(wrapper, "SolutionGroup", MAX_ENTITIES)) {
        only(group, "MetaData", "Solution");
        List<XhsttSolution> solutions = new ArrayList<>();
        for (Element solution : children(group, "Solution")) {
          solutions.add(solution(solution, instances));
        }
        groups.add(new XhsttArchive.SolutionGroup(attribute(group, "Id"), solutions));
      }
    }
    return new XhsttArchive(List.copyOf(instances.values()), groups);
  }

  private static XhsttSolution solution(Element solution, Map<String, XhsttInstance> instances) {
    only(solution, "Description", "RunningTime", "Events", "Report");
    XhsttInstance instance = resolve(instances, solution);
    List<XhsttSolution.SolutionEvent> events = new ArrayList<>();
    for (Element wrapper : children(solution, "Events")) {
      for (Element event : list(wrapper, "Event", MAX_POINTS)) {
        only(event, "Duration", "Time", "Resources");
        XhsttInstance.Event source = resolve(instance.events(), event);
        int duration =
            optional(event, "Duration") == null
                ? source.duration()
                : number(event, "Duration", 1, MAX_DURATION);
        Element time = optional(event, "Time");
        Map<String, String> resources = new LinkedHashMap<>();
        for (Element assigned : children(event, "Resources")) {
          for (Element resource : list(assigned, "Resource", MAX_ENTITIES)) {
            only(resource, "Role");
            resolve(instance.resources(), resource);
            putNew(resources, text(resource, "Role"), attribute(resource, "Reference"), event);
          }
        }
        events.add(
            new XhsttSolution.SolutionEvent(
                source.id(),
                duration,
                time == null ? null : attribute(time, "Reference"),
                resources));
      }
    }
    return new XhsttSolution(instance.id(), events);
  }

  private XhsttInstance instance(Element instance) {
    only(instance, "MetaData", "Times", "Resources", "Events", "Constraints");

    Element timesElement = child(instance, "Times");
    only(timesElement, "TimeGroups", "Time");
    Map<String, List<String>> timeGroups = new LinkedHashMap<>();
    List<String> days = new ArrayList<>();
    for (Element wrapper : children(timesElement, "TimeGroups")) {
      only(wrapper, "Day", "TimeGroup");
      for (Element group : elements(wrapper)) {
        only(group, "Name");
        String id = attribute(group, "Id");
        putNew(timeGroups, id, new ArrayList<>(), group);
        if (group.getTagName().equals("Day")) {
          days.add(id);
        }
      }
    }
    Set<String> times = new LinkedHashSet<>();
    for (Element time : limited(children(timesElement, "Time"), "Time", MAX_TIMES)) {
      only(time, "Name", "Day", "TimeGroups");
      String id = attribute(time, "Id");
      if (!times.add(id)) {
        throw new XhsttFormatException("Duplicate " + describe(time));
      }
      Set<String> memberOf = new LinkedHashSet<>();
      for (Element day : children(time, "Day")) {
        memberOf.add(attribute(day, "Reference"));
      }
      for (Element wrapper : children(time, "TimeGroups")) {
        for (Element group : list(wrapper, "TimeGroup", MAX_TIMES)) {
          memberOf.add(attribute(group, "Reference"));
        }
      }
      for (String group : memberOf) {
        require(timeGroups, group, time).add(id);
      }
    }

    Element resourcesElement = child(instance, "Resources");
    only(resourcesElement, "ResourceTypes", "ResourceGroups", "Resource");
    Set<String> types = new LinkedHashSet<>();
    for (Element wrapper : children(resourcesElement, "ResourceTypes")) {
      for (Element type : list(wrapper, "ResourceType", MAX_ENTITIES)) {
        only(type, "Name");
        types.add(attribute(type, "Id"));
      }
    }
    Map<String, ResourceGroup> resourceGroups = new LinkedHashMap<>();
    for (Element wrapper : children(resourcesElement, "ResourceGroups")) {
      for (Element group : list(wrapper, "ResourceGroup", MAX_ENTITIES)) {
        only(group, "Name", "ResourceType");
        String type = type(group, types);
        putNew(
            resourceGroups,
            attribute(group, "Id"),
            new ResourceGroup(type, new ArrayList<>()),
            group);
      }
    }
    Map<String, XhsttInstance.Resource> resources = new LinkedHashMap<>();
    for (Element resource :
        limited(children(resourcesElement, "Resource"), "Resource", MAX_ENTITIES)) {
      only(resource, "Name", "ResourceType", "ResourceGroups");
      String id = attribute(resource, "Id");
      String type = type(resource, types);
      putNew(resources, id, new XhsttInstance.Resource(id, type), resource);
      Set<String> memberOf = new LinkedHashSet<>();
      for (Element wrapper : children(resource, "ResourceGroups")) {
        for (Element group : list(wrapper, "ResourceGroup", MAX_ENTITIES)) {
          memberOf.add(attribute(group, "Reference"));
        }
      }
      for (String name : memberOf) {
        ResourceGroup group = require(resourceGroups, name, resource);
        if (!group.type().equals(type)) {
          throw new XhsttFormatException(
              describe(resource) + " is not of the type of resource group \"" + name + "\"");
        }
        group.members().add(id);
      }
    }

    Element eventsElement = child(instance, "Events");
    only(eventsElement, "EventGroups", "Event");
    Map<String, List<String>> eventGroups = new LinkedHashMap<>();
    for (Element wrapper : children(eventsElement, "EventGroups")) {
      only(wrapper, "Course", "EventGroup");
      for (Element group : elements(wrapper)) {
        only(group, "Name");
        putNew(eventGroups, attribute(group, "Id"), new ArrayList<>(), group);
      }
    }
    Map<String, XhsttInstance.Event> events = new LinkedHashMap<>();
    for (Element event : limited(children(eventsElement, "Event"), "Event", MAX_ENTITIES)) {
      only(event, "Name", "Duration", "Course", "Resources", "ResourceGroups", "EventGroups");
      for (Element wrapper : children(event, "ResourceGroups")) {
        only(wrapper);
      }
      String id = attribute(event, "Id");
      int duration = number(event, "Duration", 1, MAX_DURATION);
      putNew(
          events,
          id,
          new XhsttInstance.Event(id, duration, eventResources(event, types, resources)),
          event);
      Set<String> memberOf = new LinkedHashSet<>();
      for (Element course : children(event, "Course")) {
        memberOf.add(attribute(course, "Reference"));
      }
      for (Element wrapper : children(event, "EventGroups")) {
        for (Element group : list(wrapper, "EventGroup", MAX_ENTITIES)) {
          memberOf.add(attribute(group, "Reference"));
        }
      }
      for (String group : memberOf) {
        require(eventGroups, group, event).add(id);
      }
    }

    List<XhsttConstraint> constraints = new ArrayList<>();
    Set<String> constraintIds = new LinkedHashSet<>();
    // Evaluating an event walks its resources and its solution events, at most one per duration.
    Map<String, Long> eventWork = new LinkedHashMap<>();
    eventGroups.forEach((group, members) ->
        eventWork.put(
            group,
            members.stream()
                .map(events::get)
                .mapToLong(event -> 1L + event.duration() + event.resources().size())
                .sum()));
    Scope scope = new Scope(times, timeGroups, resources, resourceGroups, eventGroups, eventWork);
    work = 0;
    for (Element element :
        limited(elements(child(instance, "Constraints")), "Constraints", MAX_ENTITIES)) {
      XhsttConstraint constraint = constraint(element, scope);
      if (!constraintIds.add(constraint.header().id())) {
        throw new XhsttFormatException("Duplicate " + describe(element));
      }
      constraints.add(constraint);
    }

    return new XhsttInstance(
        attribute(instance, "Id"),
        List.copyOf(times),
        timeGroups,
        days,
        resources,
        events,
        eventGroups,
        constraints);
  }

  private static List<XhsttInstance.EventResource> eventResources(
      Element event, Set<String> types, Map<String, XhsttInstance.Resource> resources) {
    List<XhsttInstance.EventResource> result = new ArrayList<>();
    Set<String> roles = new LinkedHashSet<>();
    for (Element wrapper : children(event, "Resources")) {
      for (Element element : list(wrapper, "Resource", MAX_ENTITIES)) {
        only(element, "Role", "ResourceType");
        String role = optional(element, "Role") == null ? null : text(element, "Role");
        String declared = optional(element, "ResourceType") == null ? null : type(element, types);
        if (role != null && !roles.add(role)) {
          throw new XhsttFormatException(describe(event) + " repeats the role \"" + role + "\"");
        }
        if (element.hasAttribute("Reference")) {
          XhsttInstance.Resource resource = resolve(resources, element);
          if (declared != null && !declared.equals(resource.type())) {
            throw new XhsttFormatException(
                describe(event) + " preassigns " + resource.id() + " with another ResourceType");
          }
          result.add(new XhsttInstance.EventResource(resource.id(), role, resource.type()));
        } else if (role == null || declared == null) {
          throw new XhsttFormatException(
              describe(event) + ": an unassigned <Resource> needs <Role> and <ResourceType>");
        } else {
          result.add(new XhsttInstance.EventResource(null, role, declared));
        }
      }
    }
    return result;
  }

  private XhsttConstraint constraint(Element element, Scope scope) {
    return switch (element.getTagName()) {
      case "AssignResourceConstraint" -> {
        onlyInConstraint(element, "Role");
        yield new XhsttConstraint.AssignResource(
            header(element), events(element, scope), text(element, "Role"));
      }
      case "AssignTimeConstraint" -> {
        onlyInConstraint(element);
        yield new XhsttConstraint.AssignTime(header(element), events(element, scope));
      }
      case "SplitEventsConstraint" -> {
        onlyInConstraint(
            element, "MinimumDuration", "MaximumDuration", "MinimumAmount", "MaximumAmount");
        yield new XhsttConstraint.SplitEvents(
            header(element),
            events(element, scope),
            count(element, "MinimumDuration"),
            count(element, "MaximumDuration"),
            count(element, "MinimumAmount"),
            count(element, "MaximumAmount"));
      }
      case "PreferResourcesConstraint" -> {
        onlyInConstraint(element, "Resources", "Role");
        Set<String> preferred = new LinkedHashSet<>();
        for (Element resource : list(child(element, "Resources"), "Resource", MAX_ENTITIES)) {
          resolve(scope.resources(), resource);
          preferred.add(attribute(resource, "Reference"));
        }
        yield new XhsttConstraint.PreferResources(
            header(element), events(element, scope), preferred, text(element, "Role"));
      }
      case "SpreadEventsConstraint" -> {
        onlyInConstraint(element, "TimeGroups");
        Element appliesTo = child(element, "AppliesTo");
        only(appliesTo, "EventGroups");
        List<XhsttConstraint.SpreadLimit> limits = new ArrayList<>();
        long limitWork = 0;
        for (Element group : list(child(element, "TimeGroups"), "TimeGroup", MAX_TIMES)) {
          only(group, "Minimum", "Maximum");
          limitWork += 1 + resolve(scope.timeGroups(), group).size();
          limits.add(
              new XhsttConstraint.SpreadLimit(
                  attribute(group, "Reference"), count(group, "Minimum"), count(group, "Maximum")));
        }
        List<String> groups = new ArrayList<>();
        for (Element group : list(child(appliesTo, "EventGroups"), "EventGroup", MAX_POINTS)) {
          countWork(element, scope.times().size() + resolve(scope.eventWork(), group) + limitWork);
          groups.add(attribute(group, "Reference"));
        }
        yield new XhsttConstraint.SpreadEvents(header(element), groups, limits);
      }
      case "AvoidClashesConstraint" -> {
        onlyInConstraint(element);
        yield new XhsttConstraint.AvoidClashes(
            header(element), resources(element, scope, 1 + scope.times().size()));
      }
      case "AvoidUnavailableTimesConstraint" -> {
        onlyInConstraint(element, "Times");
        Set<String> unavailable = new LinkedHashSet<>();
        for (Element wrapper : children(element, "Times")) {
          for (Element time : list(wrapper, "Time", MAX_TIMES)) {
            String id = attribute(time, "Reference");
            if (!scope.times().contains(id)) {
              throw new XhsttFormatException("Unknown reference in " + describe(time));
            }
            unavailable.add(id);
          }
        }
        yield new XhsttConstraint.AvoidUnavailableTimes(
            header(element), resources(element, scope, 1 + scope.times().size()), unavailable);
      }
      case "ClusterBusyTimesConstraint" -> {
        onlyInConstraint(element, "TimeGroups", "Minimum", "Maximum");
        List<String> groups = timeGroups(element, scope);
        yield new XhsttConstraint.ClusterBusyTimes(
            header(element),
            resources(element, scope, groupsWork(groups, scope)),
            groups,
            count(element, "Minimum"),
            count(element, "Maximum"));
      }
      case "LimitBusyTimesConstraint" -> {
        onlyInConstraint(element, "TimeGroups", "Minimum", "Maximum");
        List<String> groups = timeGroups(element, scope);
        yield new XhsttConstraint.LimitBusyTimes(
            header(element),
            resources(element, scope, groupsWork(groups, scope)),
            groups,
            count(element, "Minimum"),
            count(element, "Maximum"));
      }
      default -> throw new XhsttFormatException("Unsupported constraint " + describe(element));
    };
  }

  private static XhsttConstraint.Header header(Element constraint) {
    String required = text(constraint, "Required");
    if (!required.equals("true") && !required.equals("false")) {
      throw new XhsttFormatException(
          describe(constraint) + ": <Required> must be true or false, not " + required);
    }
    String costFunction = text(constraint, "CostFunction");
    if (!costFunction.equals("Linear")) {
      throw new XhsttFormatException(
          describe(constraint) + ": unsupported <CostFunction> " + costFunction);
    }
    return new XhsttConstraint.Header(
        attribute(constraint, "Id"),
        required.equals("true"),
        number(constraint, "Weight", 0, 1_000));
  }

  private List<String> events(Element constraint, Scope scope) {
    Element appliesTo = child(constraint, "AppliesTo");
    only(appliesTo, "EventGroups");
    List<String> events = new ArrayList<>();
    for (Element group : list(child(appliesTo, "EventGroups"), "EventGroup", MAX_POINTS)) {
      List<String> members = resolve(scope.eventGroups(), group);
      countWork(constraint, resolve(scope.eventWork(), group));
      events.addAll(members);
    }
    return List.copyOf(events);
  }

  private static long groupsWork(List<String> timeGroups, Scope scope) {
    return 1 + timeGroups.stream().mapToLong(g -> 1 + scope.timeGroups().get(g).size()).sum();
  }

  private List<String> resources(Element constraint, Scope scope, long workEach) {
    Element appliesTo = child(constraint, "AppliesTo");
    only(appliesTo, "ResourceGroups", "Resources");
    List<String> resources = new ArrayList<>();
    for (Element wrapper : children(appliesTo, "ResourceGroups")) {
      for (Element group : list(wrapper, "ResourceGroup", MAX_POINTS)) {
        List<String> members = resolve(scope.resourceGroups(), group).members();
        countWork(constraint, members.size() * workEach);
        resources.addAll(members);
      }
    }
    for (Element wrapper : children(appliesTo, "Resources")) {
      for (Element resource : list(wrapper, "Resource", MAX_POINTS)) {
        resolve(scope.resources(), resource);
        countWork(constraint, workEach);
        resources.add(attribute(resource, "Reference"));
      }
    }
    return List.copyOf(resources);
  }

  private static List<String> timeGroups(Element constraint, Scope scope) {
    List<String> groups = new ArrayList<>();
    for (Element group : list(child(constraint, "TimeGroups"), "TimeGroup", MAX_TIMES)) {
      resolve(scope.timeGroups(), group);
      groups.add(attribute(group, "Reference"));
    }
    return List.copyOf(groups);
  }

  /** Bounds what the evaluator iterates, summed over every constraint of an instance. */
  private void countWork(Element constraint, long added) {
    work += added;
    if (work > MAX_WORK) {
      throw new XhsttFormatException(
          describe(constraint) + ": needs more than " + MAX_WORK + " steps of evaluation work");
    }
  }

  private record ResourceGroup(String type, List<String> members) {}

  private record Scope(
      Set<String> times,
      Map<String, List<String>> timeGroups,
      Map<String, XhsttInstance.Resource> resources,
      Map<String, ResourceGroup> resourceGroups,
      Map<String, List<String>> eventGroups,
      Map<String, Long> eventWork) {}

  private static void onlyInConstraint(Element constraint, String... specific) {
    List<String> allowed =
        new ArrayList<>(List.of("Name", "Required", "Weight", "CostFunction", "AppliesTo"));
    allowed.addAll(Arrays.asList(specific));
    only(constraint, allowed.toArray(String[]::new));
  }

  private static String type(Element element, Set<String> types) {
    Element type = child(element, "ResourceType");
    String id = attribute(type, "Reference");
    if (!types.contains(id)) {
      throw new XhsttFormatException("Unknown reference in " + describe(type));
    }
    return id;
  }

  private static <T> T resolve(Map<String, T> byId, Element reference) {
    return require(byId, attribute(reference, "Reference"), reference);
  }

  private static <T> T require(Map<String, T> byId, String id, Element where) {
    T found = byId.get(id);
    if (found == null) {
      throw new XhsttFormatException("Unknown reference \"" + id + "\" in " + describe(where));
    }
    return found;
  }

  private static <T> void putNew(Map<String, T> byId, String id, T value, Element where) {
    if (byId.put(id, value) != null) {
      throw new XhsttFormatException("Duplicate \"" + id + "\" in " + describe(where));
    }
  }

  private static List<Element> elements(Element parent) {
    List<Element> elements = new ArrayList<>();
    for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (node instanceof Element element) {
        elements.add(element);
      }
    }
    return elements;
  }

  private static List<Element> children(Element parent, String name) {
    return elements(parent).stream().filter(e -> e.getTagName().equals(name)).toList();
  }

  /** The children of a wrapper element that may only hold {@code name}. */
  private static List<Element> list(Element wrapper, String name, int max) {
    only(wrapper, name);
    return limited(elements(wrapper), name, max);
  }

  private static List<Element> limited(List<Element> elements, String name, int max) {
    if (elements.size() > max) {
      throw new XhsttFormatException("More than " + max + " <" + name + "> elements");
    }
    return elements;
  }

  private static void only(Element parent, String... allowed) {
    for (Element element : elements(parent)) {
      if (!Arrays.asList(allowed).contains(element.getTagName())) {
        throw new XhsttFormatException(
            "Unsupported " + describe(element) + " in " + describe(parent));
      }
    }
  }

  private static Element optional(Element parent, String name) {
    List<Element> found = children(parent, name);
    if (found.size() > 1) {
      throw new XhsttFormatException(describe(parent) + " has more than one <" + name + ">");
    }
    return found.isEmpty() ? null : found.getFirst();
  }

  private static Element child(Element parent, String name) {
    Element found = optional(parent, name);
    if (found == null) {
      throw new XhsttFormatException(describe(parent) + " is missing <" + name + ">");
    }
    return found;
  }

  private static String text(Element parent, String name) {
    return child(parent, name).getTextContent().strip();
  }

  private static int count(Element parent, String name) {
    return number(parent, name, 0, 1_000_000);
  }

  private static int number(Element parent, String name, int min, int max) {
    String text = text(parent, name);
    try {
      int value = Integer.parseInt(text);
      if (value >= min && value <= max) {
        return value;
      }
    } catch (NumberFormatException e) {
      // Reported below.
    }
    throw new XhsttFormatException(
        "%s: <%s> must be an integer from %d to %d, not \"%s\""
            .formatted(describe(parent), name, min, max, text));
  }

  private static String attribute(Element element, String name) {
    String value = element.getAttribute(name);
    if (value.isEmpty()) {
      throw new XhsttFormatException(describe(element) + " is missing the " + name + " attribute");
    }
    return value;
  }

  private static String describe(Element element) {
    for (String name : new String[] {"Id", "Reference"}) {
      if (element.hasAttribute(name)) {
        return "<%s %s=\"%s\">".formatted(element.getTagName(), name, element.getAttribute(name));
      }
    }
    return "<" + element.getTagName() + ">";
  }
}
