package name.ulbricht.albedo.core.editorconfig;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class GlobTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            *            | a.txt          | true
            *            | dir/a.txt      | true
            *.txt        | dir/sub/a.txt  | true
            *.txt        | a.md           | false
            a?c          | abc            | true
            a?c          | a/c            | false
            sub/*.txt    | sub/a.txt      | true
            sub/*.txt    | x/sub/a.txt    | false
            /sub/*.txt   | sub/a.txt      | true
            sub/*.txt    | sub/deep/a.txt | false
            sub/**.txt   | sub/deep/a.txt | true
            **/a.txt     | x/y/a.txt      | true
            **/a.txt     | a.txt          | true
            **/a.txt     | ba.txt         | false
            /**/a.txt    | a.txt          | true
            a/**/b.txt   | a/b.txt        | true
            a/**/b.txt   | a/x/y/b.txt    | true
            a/**/b.txt   | ab.txt         | false
            a/**/b.txt   | a/xb.txt       | false
            a**/b.txt    | a/b.txt        | true
            a**/b.txt    | ab.txt         | false
            {**/a,c}.txt | a.txt          | true
            x{**/a,c}.txt | xa.txt        | false
            [abc].txt    | b.txt          | true
            [abc].txt    | d.txt          | false
            [!abc].txt   | d.txt          | true
            [!abc].txt   | a.txt          | false
            a[!b]c       | a/c            | false
            a[!-x]c      | abc            | true
            a[+-9]c      | a/c            | false
            [a-c].txt    | b.txt          | true
            [z-a].txt    | a.txt          | false
            [\\d].txt    | d.txt          | true
            [\\d].txt    | 1.txt          | false
            *.{cmd,bat}  | run.bat        | true
            *.{cmd,bat}  | run.sh         | false
            {mvnw,mvnw.cmd} | mvnw        | true
            {mvnw,mvnw.cmd} | mvnw.cmd    | true
            {mvnw,mvnw.cmd} | mvnw.sh     | false
            *.{a,{b,c}}  | x.c            | true
            {single}.txt | {single}.txt   | true
            {single}.txt | single.txt     | false
            file{1..3}   | file2          | true
            file{1..3}   | file4          | false
            file{3..1}   | file1          | true
            file{-2..2}  | file-1         | true
            a\\*b        | a*b            | true
            a\\*b        | axb            | false
            [ab          | [ab            | true
            a.b          | axb            | false
            a😀.txt      | a😀.txt        | true
            a?.txt       | a😀.txt        | true
            a\\😀        | a😀            | true
            [x😀].txt    | 😀.txt         | true
            [x\\😀].txt  | 😀.txt         | true
            [!😀].txt    | 😁.txt         | true
            [!😀].txt    | 😀.txt         | false
            []a].txt     | ].txt          | true
            [!]].txt     | a.txt          | true
            [!]].txt     | ].txt          | false
            """)
    void matches(final String glob, final String path, final boolean expected) {
        assertEquals(expected, Glob.of(glob).matches(path), glob + " on " + path);
    }
}
