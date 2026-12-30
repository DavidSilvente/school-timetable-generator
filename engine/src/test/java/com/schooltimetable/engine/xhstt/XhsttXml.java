package com.schooltimetable.engine.xhstt;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayInputStream;

/**
 * A tiny hand-written instance: days Mon and Tue of three times each; teachers T1 and T2; rooms R1
 * and R2; event A (duration 2, T1 and a room to assign) and event B (duration 1, T1), both in
 * course C.
 */
final class XhsttXml {

  static String archive(String constraints, String solutionEvents) {
    return """
    <HighSchoolTimetableArchive>
    <Instances><Instance Id="tiny">
    <MetaData><Name>tiny</Name></MetaData>
    <Times>
      <TimeGroups><Day Id="Mon"><Name>Mon</Name></Day><Day Id="Tue"><Name>Tue</Name></Day></TimeGroups>
      %s
    </Times>
    <Resources>
      <ResourceTypes>
        <ResourceType Id="Teacher"><Name>Teacher</Name></ResourceType>
        <ResourceType Id="Room"><Name>Room</Name></ResourceType>
      </ResourceTypes>
      <ResourceGroups>
        <ResourceGroup Id="Teachers"><Name>Teachers</Name><ResourceType Reference="Teacher"/></ResourceGroup>
      </ResourceGroups>
      <Resource Id="T1"><Name>T1</Name><ResourceType Reference="Teacher"/>
        <ResourceGroups><ResourceGroup Reference="Teachers"/></ResourceGroups></Resource>
      <Resource Id="T2"><Name>T2</Name><ResourceType Reference="Teacher"/>
        <ResourceGroups><ResourceGroup Reference="Teachers"/></ResourceGroups></Resource>
      <Resource Id="R1"><Name>R1</Name><ResourceType Reference="Room"/></Resource>
      <Resource Id="R2"><Name>R2</Name><ResourceType Reference="Room"/></Resource>
    </Resources>
    <Events>
      <EventGroups>
        <Course Id="C"><Name>C</Name></Course>
        <EventGroup Id="All"><Name>All</Name></EventGroup>
      </EventGroups>
      <Event Id="A"><Name>A</Name><Duration>2</Duration><Course Reference="C"/>
        <Resources><Resource Reference="T1"/>
          <Resource><Role>Room</Role><ResourceType Reference="Room"/></Resource></Resources>
        <ResourceGroups/>
        <EventGroups><EventGroup Reference="All"/></EventGroups></Event>
      <Event Id="B"><Name>B</Name><Duration>1</Duration><Course Reference="C"/>
        <Resources><Resource Reference="T1"/></Resources>
        <EventGroups><EventGroup Reference="All"/></EventGroups></Event>
    </Events>
    <Constraints>%s</Constraints>
    </Instance></Instances>
    <SolutionGroups><SolutionGroup Id="g"><MetaData><Contributor>me</Contributor></MetaData>
      <Solution Reference="tiny"><Events>%s</Events></Solution>
    </SolutionGroup></SolutionGroups>
    </HighSchoolTimetableArchive>
    """
        .formatted(times(), constraints, solutionEvents);
  }

  private static String times() {
    StringBuilder times = new StringBuilder();
    for (String day : new String[] {"Mon", "Tue"}) {
      for (int period = 1; period <= 3; period++) {
        times.append(
            "<Time Id=\"%s%d\"><Name>t</Name><Day Reference=\"%s\"/></Time>"
                .formatted(day, period, day));
      }
    }
    return times.toString();
  }

  static String constraint(String type, boolean required, int weight, String body) {
    return """
    <%1$s Id="c-%1$s"><Name>n</Name><Required>%2$s</Required><Weight>%3$d</Weight>\
    <CostFunction>Linear</CostFunction>%4$s</%1$s>\
    """
        .formatted(type, required, weight, body);
  }

  /** A solution event; {@code time} and {@code room} may be null. */
  static String part(String event, int duration, String time, String room) {
    return "<Event Reference=\"%s\"><Duration>%d</Duration>%s%s</Event>"
        .formatted(
            event,
            duration,
            time == null ? "" : "<Time Reference=\"%s\"/>".formatted(time),
            room == null
                ? ""
                : "<Resources><Resource Reference=\"%s\"><Role>Room</Role></Resource></Resources>"
                    .formatted(room));
  }

  static XhsttArchive read(String xml) {
    return XhsttReader.read(new ByteArrayInputStream(xml.getBytes(UTF_8)));
  }
}
