package name.ulbricht.albedo.lang.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import name.ulbricht.albedo.spi.Diagnostic;
import name.ulbricht.albedo.spi.Severity;
import name.ulbricht.albedo.spi.ValidationContext;

import org.junit.jupiter.api.Test;

final class XmlSchemaValidationTest {

    private static final String PEOPLE = """
            <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
              <xs:element name="people">
                <xs:complexType>
                  <xs:sequence>
                    <xs:element name="person" maxOccurs="unbounded">
                      <xs:complexType>
                        <xs:attribute name="age" type="xs:int" use="required"/>
                      </xs:complexType>
                    </xs:element>
                  </xs:sequence>
                </xs:complexType>
              </xs:element>
            </xs:schema>
            """;

    private static final String NO_NAMESPACE = "<people xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
            + "xsi:noNamespaceSchemaLocation=\"%s\">\n%s\n</people>";

    private final XmlValidator validator = new XmlValidator();

    @Test
    void aValidTextHasNoProblems() {
        final var folder = new Folder(Map.of("people.xsd", PEOPLE));
        assertEquals(List.of(), this.validator.validate(people("people.xsd", "<person age=\"36\"/>"), folder));
        assertEquals(List.of("people.xsd"), folder.read, "the schema is read through the context");
    }

    @Test
    void anInvalidElementIsAnErrorAtItsName() {
        final var text = people("./people.xsd", "  <person age=\"old\"/>\n  <child/>");
        final var problems = this.validator.validate(text, new Folder(Map.of("people.xsd", PEOPLE)));
        assertTrue(problems.stream().allMatch(problem -> problem.severity() == Severity.ERROR));
        assertEquals(text.indexOf("person"), problems.getFirst().offset(), "the value of the age is wrong");
        assertEquals("person".length(), problems.getFirst().length());
        assertEquals(text.indexOf("child"), problems.getLast().offset(), "no child is allowed");
    }

    @Test
    void schemasWithNamespacesAndIncludesComeFromTheFolder() {
        final var schema = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:a="urn:a" targetNamespace="urn:a"
                    elementFormDefault="qualified">
                  <xs:include schemaLocation="types.xsd"/>
                  <xs:element name="a" type="a:Count"/>
                </xs:schema>
                """;
        final var types = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="urn:a">
                  <xs:simpleType name="Count"><xs:restriction base="xs:int"/></xs:simpleType>
                </xs:schema>
                """;
        final var folder = new Folder(Map.of("a.xsd", schema, "types.xsd", types));
        final var text = "<p:a xmlns:p=\"urn:a\" xmlns:i=\"http://www.w3.org/2001/XMLSchema-instance\" "
                + "i:schemaLocation=\"urn:a   a.xsd\">%s</p:a>";
        assertEquals(List.of(), this.validator.validate(text.formatted("12"), folder));
        assertFalse(this.validator.validate(text.formatted("twelve"), folder).isEmpty());
        assertTrue(folder.read.contains("types.xsd"), "an included schema is read through the context");

        final var files = new HashMap<>(Map.of("a.xsd", schema));
        final var missing = this.validator.validate(text.formatted("12"), new Folder(files));
        assertEquals(List.of(Severity.WARNING), missing.stream().map(Diagnostic::severity).toList());
        assertTrue(missing.getFirst().message().contains("types.xsd"), "the missing include is named");
        files.put("types.xsd", types);
        assertEquals(List.of(), this.validator.validate(text.formatted("12"), new Folder(files)),
                "an include that appears counts");
    }

    @Test
    void theNamesOfSchemasMayHoldAnyCharacter() {
        final var including = PEOPLE.replaceFirst(">", "><xs:include schemaLocation=\"types.xsd\"/>")
                .replace("xs:int", "Age");
        final var types = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                  <xs:simpleType name="Age"><xs:restriction base="xs:int"/></xs:simpleType>
                </xs:schema>
                """;
        for (final var name : List.of("gr\u00F6\u00DFe.xsd", "my people.xsd", "100%.xsd", "a+b#c.xsd")) {
            final var folder = new Folder(Map.of(name, including, "types.xsd", types));
            final var location = name.replace("%", "%25").replace("#", "%23");
            assertEquals(List.of(), this.validator.validate(people(location, "<person age=\"1\"/>"), folder), name);
            assertTrue(folder.read.contains("types.xsd"), name);
        }
    }

    @Test
    void aProblemOfASchemaWithABlankInItsNameIsShownAtItsLocation() {
        final var text = "<a xmlns=\"urn:a\" xmlns:i=\"" + SchemaHints.INSTANCE
                + "\" i:schemaLocation=\"urn:a a.xsd urn:b my%20b.xsd\"/>";
        final var schema = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="urn:a">
                  <xs:element name="a"/>
                </xs:schema>
                """;
        final var wrong = this.validator.validate(text,
                new Folder(Map.of("a.xsd", schema, "my b.xsd", "<xs:schema>")));
        assertEquals(1, wrong.size());
        assertEquals(text.indexOf("my%20b.xsd"), wrong.getFirst().offset());
        assertTrue(wrong.getFirst().message().contains("my b.xsd"), wrong.getFirst().message());
    }

    @Test
    void schemasOutsideOfTheFolderAreLeftOutWithoutAWord() {
        final var folder = new Folder(Map.of("people.xsd", PEOPLE));
        for (final var location : List.of("http://example.invalid/people.xsd", "file:///people.xsd", "../people.xsd",
                "sub/people.xsd", "/people.xsd", "C:\\people.xsd")) {
            assertEquals(List.of(), this.validator.validate(people(location, "<wrong/>"), folder), location);
        }
        assertEquals(List.of(), folder.read);
        assertEquals(List.of(), this.validator.validate(people("people.xsd", "<wrong/>"), ValidationContext.NONE),
                "a text that was never saved has no folder");
    }

    @Test
    void withoutOneOfItsSchemasATextIsNotCheckedAgainstTheOthers() {
        final var other = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="urn:b">
                  <xs:element name="b"/>
                </xs:schema>
                """;
        final var text = "<a xmlns=\"urn:a\" xmlns:i=\"" + SchemaHints.INSTANCE
                + "\" i:schemaLocation=\"urn:a %s urn:b %s\"/>";
        assertEquals(List.of(), this.validator.validate(text.formatted("http://example.invalid/a.xsd", "b.xsd"),
                new Folder(Map.of("b.xsd", other))), "a schema elsewhere");
        final var missing = this.validator.validate(text.formatted("a.xsd", "b.xsd"),
                new Folder(Map.of("b.xsd", other)));
        assertEquals(List.of(Severity.WARNING), missing.stream().map(Diagnostic::severity).toList());
        final var wrong = this.validator.validate(text.formatted("http://example.invalid/a.xsd", "b.xsd"),
                new Folder(Map.of("b.xsd", "<xs:schema>")));
        assertEquals(List.of(Severity.WARNING), wrong.stream().map(Diagnostic::severity).toList(),
                "a schema that cannot be used is still reported");
    }

    @Test
    void anImportWithoutAFileInTheFolderTakesTheSchemaTheTextNames() {
        final var types = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" targetNamespace="urn:b">
                  <xs:simpleType name="Count"><xs:restriction base="xs:int"/></xs:simpleType>
                </xs:schema>
                """;
        for (final var location : List.of("", "schemaLocation=\"http://example.invalid/b.xsd\"",
                "schemaLocation=\"../b.xsd\"")) {
            final var schema = """
                    <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:b="urn:b" targetNamespace="urn:a">
                      <xs:import namespace="urn:b" %s/>
                      <xs:element name="a" type="b:Count"/>
                    </xs:schema>
                    """.formatted(location);
            final var folder = new Folder(Map.of("a.xsd", schema, "b.xsd", types));
            for (final var pairs : List.of("urn:a a.xsd urn:b b.xsd", "urn:b b.xsd urn:a a.xsd")) {
                final var text = "<a xmlns=\"urn:a\" xmlns:i=\"" + SchemaHints.INSTANCE + "\" i:schemaLocation=\""
                        + pairs + "\">%s</a>";
                assertEquals(List.of(), this.validator.validate(text.formatted("12"), folder), pairs + location);
                assertTrue(this.validator.validate(text.formatted("twelve"), folder).stream()
                        .anyMatch(problem -> problem.severity() == Severity.ERROR), pairs + location);
            }
        }
    }

    @Test
    void aSchemaThatUsesOneElsewhereIsLeftOutUnlessItHasAnotherError() {
        final var schema = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                  %s
                  <xs:element name="people">
                    <xs:complexType><xs:attribute %s/></xs:complexType>
                  </xs:element>
                </xs:schema>
                """;
        final var elsewhere = "<xs:import namespace=\"http://www.w3.org/XML/1998/namespace\""
                + " schemaLocation=\"http://www.w3.org/2001/xml.xsd\"/>";
        final var text = people("people.xsd", "");
        assertEquals(List.of(), this.validator.validate(text,
                new Folder(Map.of("people.xsd", schema.formatted(elsewhere, "ref=\"xml:lang\"")))));

        for (final var wrong : List.of(schema.formatted(elsewhere, "name=\"a\" use=\"wrong\""),
                schema.formatted("", "name=\"a\" type=\"Unknown\""))) {
            final var problems = this.validator.validate(text, new Folder(Map.of("people.xsd", wrong)));
            assertEquals(List.of(Severity.WARNING), problems.stream().map(Diagnostic::severity).toList(), wrong);
        }
    }

    @Test
    void anIncludeElsewhereIsLeftOut() {
        final var including = PEOPLE.replaceFirst(">",
                "><xs:include schemaLocation=\"http://example.invalid/i.xsd\"/>");
        final var folder = new Folder(Map.of("people.xsd", including));
        assertEquals(List.of(), this.validator.validate(people("people.xsd", "<person age=\"1\"/>"), folder));
        assertEquals(1, this.validator.validate(people("people.xsd", "<wrong/>"), folder).size());
    }

    @Test
    void aMissingOrWrongSchemaInTheFolderIsAWarningAtItsLocation() {
        final var text = people("people.xsd", "<wrong/>");
        final var missing = this.validator.validate(text, new Folder(Map.of()));
        assertEquals(1, missing.size());
        assertEquals(Severity.WARNING, missing.getFirst().severity());
        assertEquals(text.indexOf("people.xsd"), missing.getFirst().offset());
        assertEquals("people.xsd".length(), missing.getFirst().length());

        final var wrong = this.validator.validate(text, new Folder(Map.of("people.xsd", "<xs:schema>")));
        assertEquals(List.of(Severity.WARNING), wrong.stream().map(Diagnostic::severity).toList());
        assertTrue(wrong.getFirst().message().contains("people.xsd"));
    }

    @Test
    void aNamespaceWithoutALocationIsAWarning() {
        final var text = "<a xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:schemaLocation=\"urn:a\"/>";
        final var problems = this.validator.validate(text, new Folder(Map.of()));
        assertEquals(1, problems.size());
        assertEquals(Severity.WARNING, problems.getFirst().severity());
        assertEquals(text.indexOf("urn:a"), problems.getFirst().offset());
    }

    @Test
    void aTextThatIsNotWellFormedIsNotCheckedAgainstItsSchema() {
        final var folder = new Folder(Map.of("people.xsd", PEOPLE));
        final var problems = this.validator.validate(people("people.xsd", "<wrong>"), folder);
        assertEquals(1, problems.size());
        assertEquals(List.of(), folder.read);
    }

    @Test
    void nothingIsLoadedFromOutside() {
        final var entity = """
                <!DOCTYPE xs:schema [<!ENTITY x SYSTEM "secret.txt">]>
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                  <xs:annotation><xs:documentation>&x;</xs:documentation></xs:annotation>
                  <xs:element name="people"/>
                </xs:schema>
                """;
        final var folder = new Folder(Map.of("people.xsd", entity, "secret.txt", "<oops"));
        assertEquals(List.of(), this.validator.validate(people("people.xsd", ""), folder),
                "the external entity stays empty");
        assertEquals(List.of("people.xsd"), folder.read, "the entity is not read from the folder");

        final var doctype = """
                <!DOCTYPE xs:schema PUBLIC "-//W3C//DTD XMLSCHEMA 200102//EN"
                    "http://www.w3.org/2001/XMLSchema.dtd">
                %s""".formatted(PEOPLE);
        assertEquals(1, this.validator.validate(people("people.xsd", "<person/>"),
                new Folder(Map.of("people.xsd", doctype))).size(), "a schema with a document type can be used");

        final var imports = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                  <xs:import namespace="urn:b" schemaLocation="http://example.invalid/b.xsd"/>
                  <xs:element name="people"/>
                </xs:schema>
                """;
        final var importing = new Folder(Map.of("people.xsd", imports));
        assertEquals(List.of(), this.validator.validate(people("people.xsd", ""), importing),
                "a schema that is not loaded is left out");
        assertEquals(List.of("people.xsd"), importing.read);
        final var text = "<!DOCTYPE people SYSTEM \"http://example.invalid/p.dtd\">"
                + people("people.xsd", "<person age=\"1\"/>");
        assertEquals(List.of(), this.validator.validate(text, new Folder(Map.of("people.xsd", PEOPLE))));
    }

    @Test
    void aMissingImportIsAWarningAndTheProblemIsMarkedAtItsSchema() {
        final var importing = """
                <xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
                  <xs:import namespace="urn:b" schemaLocation="b.xsd"/>
                  <xs:element name="people"/>
                </xs:schema>
                """;
        final var text = people("people.xsd", "");
        final var problems = this.validator.validate(text, new Folder(Map.of("people.xsd", importing)));
        assertEquals(List.of(Severity.WARNING), problems.stream().map(Diagnostic::severity).toList());
        assertTrue(problems.getFirst().message().contains("b.xsd"));
        assertEquals(text.indexOf("people.xsd"), problems.getFirst().offset());

        final var two = "<a:people xmlns:a=\"urn:a\" xmlns:xsi=\"" + SchemaHints.INSTANCE
                + "\" xsi:schemaLocation=\"urn:a a.xsd urn:b b.xsd\"/>";
        final var broken = this.validator.validate(two, new Folder(Map.of(
                "a.xsd", "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\" targetNamespace=\"urn:a\">"
                        + "<xs:element name=\"people\"/></xs:schema>",
                "b.xsd", "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\"><xs:wrong/></xs:schema>")));
        assertEquals(List.of(Severity.WARNING), broken.stream().map(Diagnostic::severity).toList());
        assertEquals(two.indexOf("b.xsd"), broken.getFirst().offset(), "the broken schema is marked");
    }

    @Test
    void aChangedSchemaCounts() {
        final var files = new HashMap<String, String>();
        files.put("people.xsd", PEOPLE);
        final var text = people("people.xsd", "<person/>");
        assertEquals(1, this.validator.validate(text, new Folder(files)).size());
        files.put("people.xsd", PEOPLE.replace(" use=\"required\"", ""));
        assertEquals(List.of(), this.validator.validate(text, new Folder(files)));
    }

    @Test
    void theHintsAreFoundWithAnyPrefix() {
        final var found = SchemaHints.find("<?xml version=\"1.0\"?>\n<!-- x -->\n<r xmlns:s=\""
                + SchemaHints.INSTANCE + "\" s:schemaLocation=\"\n  urn:a a.xsd\n  urn:b b.xsd\" xsi:type=\"t\"/>");
        assertEquals(List.of("a.xsd", "b.xsd"), found.hints().stream().map(SchemaHints.Hint::location).toList());
        assertEquals(Optional.empty(), found.unpaired());
        assertEquals(Optional.of("a b.xsd"), SchemaHints.fileName("a%20b.xsd"));
        assertEquals(Optional.of("a+b.xsd"), SchemaHints.fileName("./a+b.xsd"));
        assertEquals(Optional.of("a.xsd"), SchemaHints.fileName("a.xsd#v2"));
        assertEquals(Optional.of("a.xsd"), SchemaHints.fileName("a.xsd?x=1"));
    }

    @Test
    void aLocationWithoutANamespaceMayHoldSpaces() {
        final var text = people(" my people.xsd ", "<person age=\"1\"/>");
        assertEquals(List.of(), this.validator.validate(text, new Folder(Map.of("my people.xsd", PEOPLE))));
        final var hint = SchemaHints.find(text).hints().getFirst();
        assertEquals(text.indexOf("my people.xsd"), hint.offset());
    }

    private static String people(final String location, final String content) {
        return NO_NAMESPACE.formatted(location, content);
    }

    /// A folder in memory that notes which files are read.
    private static final class Folder implements ValidationContext {

        private final Map<String, String> files;
        private final List<String> read = new ArrayList<>();

        Folder(final Map<String, String> files) {
            this.files = files;
        }

        @Override
        public Optional<String> fileName() {
            return Optional.of("people.xml");
        }

        @Override
        public List<String> siblings() {
            return this.files.keySet().stream().sorted().toList();
        }

        @Override
        public Optional<String> read(final String name) {
            this.read.add(name);
            return Optional.ofNullable(this.files.get(name));
        }
    }
}
