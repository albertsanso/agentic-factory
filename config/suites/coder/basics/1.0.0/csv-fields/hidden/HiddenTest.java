public class HiddenTest {

    public static void main(String[] args) {
        check(Csv.fields("a,b,c").equals(java.util.List.of("a", "b", "c")), "plain fields");
        check(Csv.fields("a,\"b,c\",d").equals(java.util.List.of("a", "b,c", "d")), "a comma in quotes");
        check(Csv.fields("\"say \"\"hi\"\"\",x").equals(java.util.List.of("say \"hi\"", "x")), "doubled quotes");
        check(Csv.fields("a,,c").equals(java.util.List.of("a", "", "c")), "an empty field");
        check(Csv.fields("a,b,").equals(java.util.List.of("a", "b", "")), "an empty field at the end");
        check(Csv.fields("\"\"").equals(java.util.List.of("")), "an empty quoted field");
        check(Csv.fields("").equals(java.util.List.of("")), "an empty line");
    }

    private static void check(boolean holds, String what) {
        if (!holds) {
            throw new AssertionError(what);
        }
    }
}
