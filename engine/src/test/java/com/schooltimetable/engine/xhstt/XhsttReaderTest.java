package com.schooltimetable.engine.xhstt;

import static com.schooltimetable.engine.xhstt.XhsttXml.archive;
import static com.schooltimetable.engine.xhstt.XhsttXml.constraint;
import static com.schooltimetable.engine.xhstt.XhsttXml.part;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class XhsttReaderTest {

  private static final String VALID =
      archive(
          constraint(
              "AssignTimeConstraint",
              true,
              1,
              "<AppliesTo><EventGroups><EventGroup Reference=\"All\"/></EventGroups></AppliesTo>"),
          part("A", 2, "Mon1", "R1"));

  @Test
  void readsTimesResourcesEventsConstraintsAndSolutions() {
    XhsttArchive read = XhsttXml.read(VALID);

    XhsttInstance instance = read.instances().getFirst();
    assertThat(instance.times()).containsExactly("Mon1", "Mon2", "Mon3", "Tue1", "Tue2", "Tue3");
    assertThat(instance.days()).containsExactly("Mon", "Tue");
    assertThat(instance.timeGroups().get("Tue")).containsExactly("Tue1", "Tue2", "Tue3");
    assertThat(instance.resources().keySet()).containsExactly("T1", "T2", "R1", "R2");
    assertThat(instance.events().get("A"))
        .isEqualTo(
            new XhsttInstance.Event(
                "A",
                2,
                List.of(
                    new XhsttInstance.EventResource("T1", null, "Teacher"),
                    new XhsttInstance.EventResource(null, "Room", "Room"))));
    assertThat(instance.eventGroups())
        .isEqualTo(Map.of("C", List.of("A", "B"), "All", List.of("A", "B")));
    assertThat(instance.constraints())
        .containsExactly(
            new XhsttConstraint.AssignTime(
                new XhsttConstraint.Header("c-AssignTimeConstraint", true, 1), List.of("A", "B")));
    assertThat(read.solutionGroups().getFirst().solutions().getFirst())
        .isEqualTo(
            new XhsttSolution(
                "tiny",
                List.of(new XhsttSolution.SolutionEvent("A", 2, "Mon1", Map.of("Room", "R1")))));
  }

  @Test
  void rejectsMalformedXml() {
    assertRejected("<HighSchoolTimetableArchive><Instances>", "XML");
  }

  @Test
  void rejectsAnotherRootElement() {
    assertRejected("<Timetable/>", "<Timetable>");
  }

  @Test
  void rejectsADoctypeSoExternalEntitiesAreNeverRead(@TempDir Path dir) throws IOException {
    Path secret = Files.writeString(dir.resolve("secret.txt"), "top-secret");
    String xml =
        "<!DOCTYPE a [<!ENTITY x SYSTEM \"%s\">]><HighSchoolTimetableArchive>&x;</HighSchoolTimetableArchive>"
            .formatted(secret.toUri());

    assertThatThrownBy(() -> XhsttXml.read(xml))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining("DOCTYPE")
        .hasMessageNotContaining("top-secret");
  }

  @Test
  void rejectsADocumentAboveTheSizeLimit() {
    byte[] huge = new byte[10 * 1024 * 1024 + 1];

    assertThatThrownBy(() -> XhsttReader.read(new ByteArrayInputStream(huge)))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining("bytes");
  }

  @Test
  void rejectsADocumentNestedTooDeeply() {
    assertRejected("<a>".repeat(10_000) + "</a>".repeat(10_000), "XML");
  }

  @Test
  void rejectsTooManyPointsOfApplication() {
    String refs = "<EventGroup Reference=\"All\"/>".repeat(60_000);
    assertRejected(
        archive(
            constraint(
                "AssignTimeConstraint",
                true,
                1,
                "<AppliesTo><EventGroups>" + refs + "</EventGroups></AppliesTo>"),
            ""),
        "evaluation work");
  }

  @Test
  void rejectsSpreadEventsThatWouldMakeTheEvaluatorDoTooMuchWork() {
    String refs = "<EventGroup Reference=\"C\"/>".repeat(6_000);
    String limits =
        "<TimeGroup Reference=\"Mon\"><Minimum>0</Minimum><Maximum>1</Maximum></TimeGroup>"
            + "<TimeGroup Reference=\"Tue\"><Minimum>0</Minimum><Maximum>1</Maximum></TimeGroup>";
    assertRejected(
        archive(
            constraint(
                "SpreadEventsConstraint",
                false,
                1,
                "<AppliesTo><EventGroups>"
                    + refs
                    + "</EventGroups></AppliesTo><TimeGroups>"
                    + limits
                    + "</TimeGroups>"),
            ""),
        "evaluation work");
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "AssignTimeConstraint",
        "AssignResourceConstraint",
        "PreferResourcesConstraint",
        "SplitEventsConstraint",
        "AvoidClashesConstraint",
        "AvoidUnavailableTimesConstraint",
        "ClusterBusyTimesConstraint",
        "LimitBusyTimesConstraint"
      })
  void rejectsConstraintsThatWouldMakeTheEvaluatorDoTooMuchWork(String type) {
    // 20 000 references stay under the limit unless what each one makes the evaluator do counts.
    String events =
        "<AppliesTo><EventGroups>"
            + "<EventGroup Reference=\"All\"/>".repeat(20_000)
            + "</EventGroups></AppliesTo>";
    String resources =
        "<AppliesTo><Resources>"
            + "<Resource Reference=\"T1\"/>".repeat(20_000)
            + "</Resources></AppliesTo>";
    String busy =
        "<TimeGroups><TimeGroup Reference=\"Mon\"/><TimeGroup Reference=\"Tue\"/></TimeGroups>"
            + "<Minimum>0</Minimum><Maximum>1</Maximum>";
    String body =
        switch (type) {
          case "AssignTimeConstraint" -> events;
          case "AssignResourceConstraint" -> events + "<Role>Room</Role>";
          case "PreferResourcesConstraint" -> events + "<Resources/><Role>Room</Role>";
          case "SplitEventsConstraint" ->
              events
                  + "<MinimumDuration>1</MinimumDuration><MaximumDuration>1</MaximumDuration>"
                  + "<MinimumAmount>1</MinimumAmount><MaximumAmount>1</MaximumAmount>";
          case "AvoidClashesConstraint" -> resources;
          case "AvoidUnavailableTimesConstraint" -> resources + "<Times/>";
          default -> resources + busy;
        };

    assertRejected(archive(constraint(type, false, 1, body), ""), "evaluation work");
  }

  @Test
  void doesNotProcessXInclude(@TempDir Path dir) throws IOException {
    Path secret = Files.writeString(dir.resolve("secret.txt"), "top-secret");
    String xml =
        VALID.replace(
            "<Constraints>",
            "<Constraints><xi:include xmlns:xi=\"http://www.w3.org/2001/XInclude\" href=\"%s\" parse=\"text\"/>"
                .formatted(secret.toUri()));

    assertThatThrownBy(() -> XhsttXml.read(xml))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining("<xi:include>")
        .hasMessageNotContaining("top-secret");
  }

  @Test
  void rejectsEntityExpansionBombs() {
    StringBuilder dtd = new StringBuilder("<!DOCTYPE a [<!ENTITY e0 \"lol\">");
    for (int i = 1; i <= 9; i++) {
      dtd.append("<!ENTITY e%d \"%s\">".formatted(i, ("&e" + (i - 1) + ";").repeat(10)));
    }
    assertRejected(dtd + "]><a>&e9;</a>", "DOCTYPE");
  }

  @Test
  void rejectsAnExternalDtd(@TempDir Path dir) {
    assertRejected(
        "<!DOCTYPE a SYSTEM \"%s\"><a/>".formatted(dir.resolve("a.dtd").toUri()), "DOCTYPE");
  }

  @Test
  void rejectsAnElementWithTooManyAttributes() {
    StringBuilder xml = new StringBuilder("<HighSchoolTimetableArchive");
    for (int i = 0; i < 20_000; i++) {
      xml.append(" a").append(i).append("=\"\"");
    }
    assertRejected(xml.append("/>").toString(), "attributes");
  }

  @Test
  void rejectsTooManyElements() {
    assertRejected(
        VALID.replace("</TimeGroups>\n", "</TimeGroups>\n" + "<Time/>".repeat(1_001)),
        "More than 1000 <Time>");
  }

  @Test
  void rejectsInvalidElementsNamingThem() {
    assertRejected(VALID.replace("<Duration>2</Duration><Course", "<Course"), "<Duration>");
    assertRejected(
        VALID.replace("<Duration>2</Duration><Course", "<Duration>x</Duration><Course"),
        "<Duration>");
    assertRejected(
        VALID.replace("<Duration>2</Duration><Course", "<Duration>0</Duration><Course"),
        "<Duration>");
    assertRejected(VALID.replace("<Weight>1</Weight>", "<Weight>1001</Weight>"), "<Weight>");
    assertRejected(VALID.replace("<Required>true", "<Required>yes"), "<Required>");
    assertRejected(
        VALID.replace("<Resource Reference=\"T1\"/>", "<Resource Reference=\"T9\"/>"), "T9");
    assertRejected(VALID.replace("<Resource Id=\"T2\">", "<Resource Id=\"T1\">"), "T1");
    assertRejected(VALID.replace("<Time Reference=\"Mon1\"/>", "<Time/>"), "<Time>");
    assertRejected(
        VALID.replace("Solution Reference=\"tiny\"", "Solution Reference=\"other\""), "other");
    assertRejected(VALID.replace("Event Reference=\"A\"", "Event Reference=\"Z\""), "Z");
  }

  @Test
  void rejectsWhatItDoesNotSupportInsteadOfIgnoringIt() {
    assertRejected(VALID.replace("Linear", "Quadratic"), "Quadratic");
    assertRejected(
        VALID.replace("AssignTimeConstraint", "LinkEventsConstraint"), "<LinkEventsConstraint Id=");
    assertRejected(
        VALID.replace(
            "<Duration>2</Duration><Course", "<Duration>2</Duration><Workload>1</Workload><Course"),
        "<Workload>");
    assertRejected(
        VALID.replace(
            "<ResourceGroups/>",
            "<ResourceGroups><ResourceGroup Reference=\"Teachers\"/></ResourceGroups>"),
        "<ResourceGroup Reference=");
  }

  private static void assertRejected(String xml, String named) {
    assertThatThrownBy(() -> XhsttXml.read(xml))
        .isInstanceOf(XhsttFormatException.class)
        .hasMessageContaining(named);
  }
}
