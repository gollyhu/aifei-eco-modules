/*
 * Copyright 2014-2026 糊搞 (3722711@qq.com)
 *
 * https://gitee.com/gollyhu
 */

package cn.hg.aifei.cache;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 源码注释门禁：{@code src/main/java/cn/hg/aifei/cache} 下每个方法声明与构造器声明之前必须有一行紧邻的
 * 注释（行注释、块注释或 javadoc）。
 *
 * <p>解析按源码文本词法切分后逐层进行：类型体成员层识别方法与构造器（含接口 / 抽象方法、泛型方法、
 * 数组返回类型、多行签名与带注解参数），嵌套类型与匿名类体递归进入；方法体、lambda 块与初始化块整体
 * 跳过，其中的控制流语句不视为声明。识别只依赖语法形态，不维护类名或方法名白名单。</p>
 *
 * <p>依赖相对路径，必须在模块根目录执行（surefire 工作目录固定为模块根）。</p>
 */
public class MethodCommentGateTest {

    private static final Path SOURCE_ROOT = Paths.get("src/main/java/cn/hg/aifei/cache");

    private static final Set<String> MODIFIERS = new HashSet<>(Arrays.asList(
            "public", "protected", "private", "static", "final", "abstract", "default",
            "synchronized", "native", "strictfp", "transient", "volatile"));

    /**
     * 门禁确实扫到全部主源码文件：扫描文件数等于源码目录下实际的 {@code .java} 数量，且覆盖四个包目录。
     */
    @Test
    public void shouldScanEveryMainSourceFile() throws IOException {
        assertTrue("源码目录不存在: " + SOURCE_ROOT.toAbsolutePath(), Files.isDirectory(SOURCE_ROOT));
        List<Path> files = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(SOURCE_ROOT)) {
            paths.filter(path -> path.toString().endsWith(".java")).forEach(files::add);
        }
        assertTrue("源码目录下未找到任何 .java 文件: " + SOURCE_ROOT.toAbsolutePath(), !files.isEmpty());

        ScanReport report = scanAll();
        assertEquals("扫描文件数必须等于源码目录下的 .java 数量", files.size(), report.filesScanned);
        assertTrue("至少应覆盖根包与 caffeine / internal / redis 三个子包目录，实际: "
                        + report.packageDirectories,
                report.packageDirectories.containsAll(Arrays.asList("", "caffeine", "internal", "redis")));
    }

    /**
     * 主源码下每个方法声明与构造器声明之前都有一行紧邻的注释，且实际扫描到的方法与构造器样本不为零。
     */
    @Test
    public void shouldCommentEveryMethodAndConstructor() throws IOException {
        ScanReport report = scanAll();
        assertTrue("未扫描到任何方法声明", report.methodCount > 0);
        assertTrue("未扫描到任何构造器声明", report.constructorCount > 0);
        assertTrue("下列方法或构造器缺少紧邻的注释:\n" + join(report.violations),
                report.violations.isEmpty());
    }

    /**
     * 自证不空转：缺注释的方法、构造器（含匿名类体与接口 / 枚举方法）必须被识别出来，
     * 而行尾注释与隔空行的注释都不算数。
     */
    @Test
    public void shouldReportUncommentedMethodAndConstructor() {
        String snippet = source(
                "class Sample {",
                "",
                "    private int value; // 行尾注释不算下一成员的注释",
                "    void missing() {",
                "    }",
                "",
                "    /** 与声明之间隔了空行。 */",
                "",
                "    void detached() {",
                "    }",
                "",
                "    Sample() {",
                "    }",
                "",
                "    // 注释紧邻声明，合法。",
                "    void commented() {",
                "    }",
                "",
                "    /** 方法体内的匿名类体同样受检。 */",
                "    void holder() {",
                "        Runnable task = new Runnable() {",
                "            @Override",
                "            public void run() {",
                "            }",
                "        };",
                "    }",
                "}",
                "",
                "interface Contract {",
                "    String name();",
                "}",
                "",
                "enum Kind {",
                "    FIRST,",
                "    SECOND;",
                "    String label() {",
                "        return name();",
                "    }",
                "}");

        ScanResult result = scan(snippet, "Sample.java");

        assertEquals(Arrays.asList(
                "Sample.java:4 method missing",
                "Sample.java:9 method detached",
                "Sample.java:12 constructor Sample",
                "Sample.java:22 method run",
                "Sample.java:30 method name",
                "Sample.java:36 method label"), texts(result.violations));
        assertEquals("识别到的方法数", 7, result.methodCount);
        assertEquals("识别到的构造器数", 1, result.constructorCount);
    }

    /**
     * 有注释的声明不会被误报：多行签名、泛型方法、数组返回类型、带注解参数、接口 / 抽象方法、
     * 枚举常量之后的成员、初始化块、控制流、lambda 块、匿名类体与嵌套类型都按同一规则识别。
     */
    @Test
    public void shouldAcceptAllCommentedDeclarationForms() {
        String snippet = source(
                "/** 接口。 */",
                "interface Contract {",
                "    /** 接口方法以分号结尾。 */",
                "    String name();",
                "",
                "    /** 默认方法。 */",
                "    default int size() {",
                "        return 0;",
                "    }",
                "",
                "    /** 泛型接口方法。 */",
                "    <T> T load(String key);",
                "}",
                "",
                "/** 枚举：常量之后的成员照常识别。 */",
                "enum Kind {",
                "    /** 甲。 */",
                "    FIRST,",
                "    /** 乙。 */",
                "    SECOND;",
                "",
                "    /** 枚举方法。 */",
                "    String label() {",
                "        return name();",
                "    }",
                "}",
                "",
                "/** 外层类型。 */",
                "public abstract class Sample {",
                "",
                "    // 实例初始化块不是声明。",
                "    {",
                "        int ignored = 0;",
                "    }",
                "",
                "    // 静态初始化块不是声明。",
                "    static {",
                "        int ignored = 0;",
                "    }",
                "",
                "    /** 字段初始化里的匿名类体：成员同样受检。 */",
                "    private final Runnable task = new Runnable() {",
                "        /** 匿名类方法。 */",
                "        @Override",
                "        public void run() {",
                "            int value = 0;",
                "        }",
                "    };",
                "",
                "    /** 构造器。 */",
                "    protected Sample() {",
                "    }",
                "",
                "    /**",
                "     * 多行签名、泛型方法、数组返回类型与带注解参数。",
                "     */",
                "    @SuppressWarnings(\"unchecked\")",
                "    public static <T> byte[][] convert(",
                "            @SuppressWarnings(\"unused\") String name,",
                "            java.util.List<? extends T> values) throws IllegalStateException {",
                "        return null;",
                "    }",
                "",
                "    // 抽象方法以分号结尾。",
                "    protected abstract void hook(String name);",
                "",
                "    /** 控制流、lambda 块与匿名类体。 */",
                "    void runAll(int[] numbers) {",
                "        if (numbers == null) {",
                "            return;",
                "        } else if (numbers.length == 0) {",
                "            return;",
                "        }",
                "        for (int i = 0; i < numbers.length; i++) {",
                "            while (i < 0) {",
                "                i++;",
                "            }",
                "        }",
                "        switch (numbers.length) {",
                "            case 0:",
                "                break;",
                "            default:",
                "                break;",
                "        }",
                "        try {",
                "            synchronized (this) {",
                "                Runnable lambda = () -> {",
                "                    int local = 1;",
                "                };",
                "                Runnable anonymous = new Runnable() {",
                "                    /** 方法体内的匿名类方法。 */",
                "                    @Override",
                "                    public void run() {",
                "                        int inner = 2;",
                "                    }",
                "                };",
                "                lambda.run();",
                "                anonymous.run();",
                "            }",
                "        } catch (RuntimeException e) {",
                "            throw e;",
                "        }",
                "    }",
                "",
                "    /** 嵌套类型自身。 */",
                "    static final class Nested {",
                "        /** 嵌套构造器。 */",
                "        Nested() {",
                "        }",
                "    }",
                "}");

        ScanResult result = scan(snippet, "AllForms.java");

        assertTrue("有注释的声明不应被误报: " + result.violations, result.violations.isEmpty());
        assertEquals("识别到的方法数", 9, result.methodCount);
        assertEquals("识别到的构造器数", 2, result.constructorCount);
    }

    /**
     * 扫描 {@code src/main/java/cn/hg/aifei/cache} 下全部主源码文件并汇总结果。
     */
    private static ScanReport scanAll() throws IOException {
        if (!Files.isDirectory(SOURCE_ROOT)) {
            throw new IllegalStateException("源码目录不存在: " + SOURCE_ROOT.toAbsolutePath());
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(SOURCE_ROOT)) {
            paths.filter(path -> path.toString().endsWith(".java")).sorted().forEach(files::add);
        }
        int methods = 0;
        int constructors = 0;
        List<Violation> violations = new ArrayList<>();
        Set<String> packageDirectories = new LinkedHashSet<>();
        for (Path file : files) {
            ScanResult result = scan(read(file), file.toString());
            methods += result.methodCount;
            constructors += result.constructorCount;
            violations.addAll(result.violations);
            Path parent = file.getParent() == null ? SOURCE_ROOT : file.getParent();
            packageDirectories.add(SOURCE_ROOT.relativize(parent).toString().replace('\\', '/'));
        }
        return new ScanReport(files.size(), methods, constructors, violations, packageDirectories);
    }

    /**
     * 以 UTF-8 读取一个源码文件。
     */
    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    /**
     * 扫描一段源码文本。
     */
    private static ScanResult scan(String source, String fileName) {
        return new SourceScanner(source, fileName).scan();
    }

    /**
     * 把多行文本拼成带换行的源码文本。
     */
    private static String source(String... lines) {
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            builder.append(line).append('\n');
        }
        return builder.toString();
    }

    /**
     * 把违规项转成可比较的文本列表。
     */
    private static List<String> texts(List<Violation> violations) {
        List<String> result = new ArrayList<>();
        for (Violation violation : violations) {
            result.add(violation.toString());
        }
        return result;
    }

    /**
     * 把违规项拼成断言消息。
     */
    private static String join(List<Violation> violations) {
        StringBuilder builder = new StringBuilder();
        for (Violation violation : violations) {
            builder.append(violation).append('\n');
        }
        return builder.toString();
    }

    /**
     * 一次全量扫描的汇总结果。
     */
    private static final class ScanReport {

        final int filesScanned;
        final int methodCount;
        final int constructorCount;
        final List<Violation> violations;
        final Set<String> packageDirectories;

        /**
         * 保存汇总数据。
         */
        ScanReport(int filesScanned, int methodCount, int constructorCount, List<Violation> violations,
                   Set<String> packageDirectories) {
            this.filesScanned = filesScanned;
            this.methodCount = methodCount;
            this.constructorCount = constructorCount;
            this.violations = violations;
            this.packageDirectories = packageDirectories;
        }
    }

    /**
     * 单个文件的扫描结果。
     */
    private static final class ScanResult {

        final int methodCount;
        final int constructorCount;
        final List<Violation> violations;

        /**
         * 保存单个文件的扫描数据。
         */
        ScanResult(int methodCount, int constructorCount, List<Violation> violations) {
            this.methodCount = methodCount;
            this.constructorCount = constructorCount;
            this.violations = violations;
        }
    }

    /**
     * 一条违规：文件、声明首行、声明种类与名称。
     */
    private static final class Violation {

        final String file;
        final int line;
        final String kind;
        final String name;

        /**
         * 保存一条违规。
         */
        Violation(String file, int line, String kind, String name) {
            this.file = file;
            this.line = line;
            this.kind = kind;
            this.name = name;
        }

        /**
         * 转为「文件:行号 种类 名称」文本，便于断言比较。
         */
        @Override
        public String toString() {
            return file + ":" + line + " " + kind + " " + name;
        }
    }

    /**
     * 词法单元种类。
     */
    private enum TokenKind {
        WORD, SYMBOL, LITERAL, LINE_COMMENT, BLOCK_COMMENT, JAVADOC
    }

    /**
     * 词法单元：文本、种类、起止行号，以及注释是否位于所在行的行首（前面只有空白）。
     */
    private static final class Token {

        final String text;
        final TokenKind kind;
        final int line;
        final int endLine;
        final boolean startsLine;

        /**
         * 保存词法单元数据。
         */
        Token(String text, TokenKind kind, int line, int endLine, boolean startsLine) {
            this.text = text;
            this.kind = kind;
            this.line = line;
            this.endLine = endLine;
            this.startsLine = startsLine;
        }

        /**
         * 是否为注释（行注释、块注释或 javadoc）。
         */
        boolean isComment() {
            return kind == TokenKind.LINE_COMMENT || kind == TokenKind.BLOCK_COMMENT
                    || kind == TokenKind.JAVADOC;
        }
    }

    /**
     * 源码扫描器：词法切分后在类型体成员层识别方法与构造器，并检查其前方是否紧邻一行注释。
     */
    private static final class SourceScanner {

        private final List<Token> tokens;
        private final String fileName;
        private final List<Violation> violations = new ArrayList<>();
        private int index;
        private int methodCount;
        private int constructorCount;

        /**
         * 切分源码并绑定文件名（用于违规定位）。
         */
        SourceScanner(String source, String fileName) {
            this.tokens = tokenize(source);
            this.fileName = fileName;
        }

        /**
         * 执行扫描并返回方法数、构造器数与违规清单。
         */
        ScanResult scan() {
            parseFile();
            return new ScanResult(methodCount, constructorCount, violations);
        }

        /**
         * 文件级：找到每个顶层类型声明并进入其类型体。
         */
        private void parseFile() {
            int scan = 0;
            while (scan < tokens.size()) {
                Token token = tokens.get(scan);
                if (token.isComment()) {
                    scan++;
                    continue;
                }
                String text = token.text;
                boolean typeKeyword = text.equals("class") || text.equals("interface")
                        || text.equals("enum");
                if (typeKeyword && !isDotBefore(scan)) {
                    int brace = findTypeBodyBrace(scan + 1);
                    if (brace < 0) {
                        return;
                    }
                    index = brace + 1;
                    parseTypeBody(text.equals("enum"));
                    scan = index;
                    continue;
                }
                scan++;
            }
        }

        /**
         * 从给定位置向后找到类型体的开括号，跳过泛型、extends / implements 与注解参数。
         */
        private int findTypeBodyBrace(int from) {
            int paren = 0;
            int bracket = 0;
            int angle = 0;
            for (int scan = from; scan < tokens.size(); scan++) {
                Token token = tokens.get(scan);
                if (token.isComment()) {
                    continue;
                }
                String text = token.text;
                if (paren == 0 && bracket == 0 && angle == 0 && text.equals("{")) {
                    return scan;
                }
                if (text.equals("(")) {
                    paren++;
                } else if (text.equals(")")) {
                    paren--;
                } else if (text.equals("[")) {
                    bracket++;
                } else if (text.equals("]")) {
                    bracket--;
                } else if (text.equals("<")) {
                    angle++;
                } else if (text.equals(">") && angle > 0) {
                    angle--;
                }
            }
            return -1;
        }

        /**
         * 类型体成员层：逐个处理成员，直到配对的闭括号。
         */
        private void parseTypeBody(boolean enumBody) {
            if (enumBody) {
                skipEnumConstants();
            }
            while (index < tokens.size()) {
                Token token = tokens.get(index);
                if (token.isComment()) {
                    index++;
                    continue;
                }
                if (token.text.equals("}")) {
                    index++;
                    return;
                }
                if (token.text.equals(";")) {
                    index++;
                    continue;
                }
                parseMember();
            }
        }

        /**
         * 枚举常量段：跳过常量（含参数与常量类体），到分号或类型体闭括号为止。
         */
        private void skipEnumConstants() {
            while (index < tokens.size()) {
                Token token = tokens.get(index);
                if (token.isComment()) {
                    index++;
                    continue;
                }
                String text = token.text;
                if (text.equals("}")) {
                    return;
                }
                if (text.equals(";")) {
                    index++;
                    return;
                }
                if (text.equals("(")) {
                    index = skipBalancedParens(index);
                    continue;
                }
                if (text.equals("{")) {
                    index++;
                    parseTypeBody(false);
                    continue;
                }
                index++;
            }
        }

        /**
         * 解析单个成员：注解与修饰符之后，按成员头部形态区分类型声明、方法 / 构造器、初始化块与字段。
         */
        private void parseMember() {
            int memberStart = index;
            while (isAnnotationAt(index)) {
                index = skipAnnotationAt(index);
            }
            while (index < tokens.size() && tokens.get(index).kind == TokenKind.WORD
                    && MODIFIERS.contains(tokens.get(index).text)) {
                index++;
            }
            if (index >= tokens.size()) {
                return;
            }
            if (tokens.get(index).text.equals("{")) {
                index++;
                skipBlock();
                return;
            }

            int scan = index;
            int paren = 0;
            int bracket = 0;
            int angle = 0;
            int firstParen = -1;
            int terminator = -1;
            boolean typeDeclaration = false;
            boolean enumDeclaration = false;
            while (scan < tokens.size()) {
                Token token = tokens.get(scan);
                if (token.isComment()) {
                    scan++;
                    continue;
                }
                String text = token.text;
                if (paren == 0 && bracket == 0 && angle == 0) {
                    if (text.equals("@") && isAnnotationAt(scan)) {
                        scan = skipAnnotationAt(scan);
                        continue;
                    }
                    if (text.equals("(")) {
                        firstParen = scan;
                        paren++;
                        scan++;
                        continue;
                    }
                    if (text.equals("=")) {
                        terminator = scan;
                        break;
                    }
                    if (text.equals("{") || text.equals(";")) {
                        terminator = scan;
                        break;
                    }
                    if (text.equals("class") || text.equals("interface") || text.equals("enum")) {
                        typeDeclaration = true;
                        enumDeclaration = text.equals("enum");
                    }
                }
                if (text.equals("(")) {
                    paren++;
                } else if (text.equals(")")) {
                    paren--;
                } else if (text.equals("[")) {
                    bracket++;
                } else if (text.equals("]")) {
                    bracket--;
                } else if (text.equals("<")) {
                    angle++;
                } else if (text.equals(">") && angle > 0) {
                    angle--;
                }
                scan++;
            }
            if (terminator < 0) {
                index = tokens.size();
                return;
            }
            String terminatorText = tokens.get(terminator).text;
            if (typeDeclaration) {
                index = terminator + 1;
                if (terminatorText.equals("{")) {
                    parseTypeBody(enumDeclaration);
                }
                return;
            }
            if (firstParen >= 0) {
                recordDeclaration(memberStart, firstParen);
                index = terminator + 1;
                if (terminatorText.equals("{")) {
                    skipBlock();
                }
                return;
            }
            index = terminator + 1;
            if (terminatorText.equals("=")) {
                skipFieldRest();
            }
        }

        /**
         * 记录一个方法或构造器：区分二者、计数，并检查声明头部之前是否紧邻一行注释。
         */
        private void recordDeclaration(int memberStart, int firstParen) {
            int nameIndex = previousNonComment(firstParen);
            String name = nameIndex >= 0 ? tokens.get(nameIndex).text : "<unknown>";
            boolean constructor = isConstructor(index, nameIndex);
            if (constructor) {
                constructorCount++;
            } else {
                methodCount++;
            }
            if (!hasLeadingComment(memberStart)) {
                violations.add(new Violation(fileName, tokens.get(memberStart).line,
                        constructor ? "constructor" : "method", name));
            }
        }

        /**
         * 方法名之前（去掉修饰符与方法级类型参数后）没有剩余 token 即为构造器，否则为方法。
         */
        private boolean isConstructor(int coreStart, int nameIndex) {
            int scan = coreStart;
            while (scan < nameIndex) {
                Token token = tokens.get(scan);
                if (token.isComment()) {
                    scan++;
                    continue;
                }
                if (token.text.equals("<")) {
                    int angle = 0;
                    while (scan < nameIndex) {
                        Token inner = tokens.get(scan);
                        if (!inner.isComment()) {
                            if (inner.text.equals("<")) {
                                angle++;
                            } else if (inner.text.equals(">")) {
                                angle--;
                                if (angle == 0) {
                                    scan++;
                                    break;
                                }
                            }
                        }
                        scan++;
                    }
                    continue;
                }
                return false;
            }
            return true;
        }

        /**
         * 声明头部之前是否紧邻一行注释：上一 token 为注释、该注释独占行首，且结束于声明首行的前一行。
         */
        private boolean hasLeadingComment(int memberStart) {
            if (memberStart <= 0) {
                return false;
            }
            Token previous = tokens.get(memberStart - 1);
            return previous.isComment() && previous.startsLine
                    && previous.endLine == tokens.get(memberStart).line - 1;
        }

        /**
         * 跳过字段初始化的剩余部分：到分号为止，途中遇到匿名类体则递归检查其成员。
         */
        private void skipFieldRest() {
            while (index < tokens.size()) {
                Token token = tokens.get(index);
                if (token.isComment()) {
                    index++;
                    continue;
                }
                String text = token.text;
                if (text.equals(";")) {
                    index++;
                    return;
                }
                if (text.equals("{")) {
                    int brace = index;
                    index++;
                    if (isAnonymousClassBody(brace)) {
                        parseTypeBody(false);
                    } else {
                        skipBlock();
                    }
                    continue;
                }
                if (text.equals("class") && !isDotBefore(index)) {
                    index++;
                    skipLocalTypeDeclaration();
                    continue;
                }
                index++;
            }
        }

        /**
         * 跳过一个代码块（方法体、初始化块、lambda 块或控制流块）；其中的匿名类体与局部类仍递归检查。
         */
        private void skipBlock() {
            while (index < tokens.size()) {
                Token token = tokens.get(index);
                if (token.isComment()) {
                    index++;
                    continue;
                }
                String text = token.text;
                if (text.equals("}")) {
                    index++;
                    return;
                }
                if (text.equals("{")) {
                    int brace = index;
                    index++;
                    if (isAnonymousClassBody(brace)) {
                        parseTypeBody(false);
                    } else {
                        skipBlock();
                    }
                    continue;
                }
                if (text.equals("class") && !isDotBefore(index)) {
                    index++;
                    skipLocalTypeDeclaration();
                    continue;
                }
                index++;
            }
        }

        /**
         * 跳过一个局部类声明（{@code class} 关键字之后），其类型体照常检查。
         */
        private void skipLocalTypeDeclaration() {
            while (index < tokens.size()) {
                Token token = tokens.get(index);
                if (token.isComment()) {
                    index++;
                    continue;
                }
                if (token.text.equals("{")) {
                    index++;
                    parseTypeBody(false);
                    return;
                }
                if (token.text.equals(";")) {
                    index++;
                    return;
                }
                index++;
            }
        }

        /**
         * 判断某个开括号是否为匿名类体：形如 {@code new 类型(参数) {} }。
         */
        private boolean isAnonymousClassBody(int brace) {
            int previous = previousNonComment(brace);
            if (previous < 0 || !tokens.get(previous).text.equals(")")) {
                return false;
            }
            int openParen = matchingOpenParen(previous);
            if (openParen < 0) {
                return false;
            }
            int before = previousNonComment(openParen);
            if (before < 0) {
                return false;
            }
            if (tokens.get(before).text.equals(">")) {
                int depth = 0;
                int scan = before;
                while (scan >= 0) {
                    Token token = tokens.get(scan);
                    if (!token.isComment()) {
                        if (token.text.equals(">")) {
                            depth++;
                        } else if (token.text.equals("<")) {
                            depth--;
                            if (depth == 0) {
                                break;
                            }
                        }
                    }
                    scan--;
                }
                before = previousNonComment(scan);
            }
            if (before < 0 || tokens.get(before).kind != TokenKind.WORD) {
                return false;
            }
            while (true) {
                int dot = previousNonComment(before);
                if (dot < 0 || !tokens.get(dot).text.equals(".")) {
                    break;
                }
                int part = previousNonComment(dot);
                if (part < 0 || tokens.get(part).kind != TokenKind.WORD) {
                    break;
                }
                before = part;
            }
            int keyword = previousNonComment(before);
            return keyword >= 0 && tokens.get(keyword).text.equals("new");
        }

        /**
         * 找到与给定闭括号配对的左括号。
         */
        private int matchingOpenParen(int closeIndex) {
            int depth = 0;
            for (int scan = closeIndex; scan >= 0; scan--) {
                Token token = tokens.get(scan);
                if (token.isComment()) {
                    continue;
                }
                if (token.text.equals(")")) {
                    depth++;
                } else if (token.text.equals("(")) {
                    depth--;
                    if (depth == 0) {
                        return scan;
                    }
                }
            }
            return -1;
        }

        /**
         * 找到给定位置之前最近的代码 token。
         */
        private int previousNonComment(int from) {
            for (int scan = from - 1; scan >= 0; scan--) {
                if (!tokens.get(scan).isComment()) {
                    return scan;
                }
            }
            return -1;
        }

        /**
         * 给定位置之前最近的非注释 token 是否为点号。
         */
        private boolean isDotBefore(int position) {
            int previous = previousNonComment(position);
            return previous >= 0 && tokens.get(previous).text.equals(".");
        }

        /**
         * 当前位置是否为注解起始（排除 {@code @interface} 声明）。
         */
        private boolean isAnnotationAt(int position) {
            if (position >= tokens.size() || !tokens.get(position).text.equals("@")) {
                return false;
            }
            int next = position + 1;
            while (next < tokens.size() && tokens.get(next).isComment()) {
                next++;
            }
            return next < tokens.size() && tokens.get(next).kind == TokenKind.WORD
                    && !tokens.get(next).text.equals("interface");
        }

        /**
         * 跳过一条注解（含限定名与可选的参数列表），返回其后的位置。
         */
        private int skipAnnotationAt(int position) {
            int scan = position + 1;
            while (scan < tokens.size() && tokens.get(scan).isComment()) {
                scan++;
            }
            while (scan < tokens.size() && tokens.get(scan).kind == TokenKind.WORD) {
                scan++;
                int next = scan;
                while (next < tokens.size() && tokens.get(next).isComment()) {
                    next++;
                }
                if (next < tokens.size() && tokens.get(next).text.equals(".")) {
                    scan = next + 1;
                    while (scan < tokens.size() && tokens.get(scan).isComment()) {
                        scan++;
                    }
                } else {
                    break;
                }
            }
            int next = scan;
            while (next < tokens.size() && tokens.get(next).isComment()) {
                next++;
            }
            if (next < tokens.size() && tokens.get(next).text.equals("(")) {
                return skipBalancedParens(next);
            }
            return next;
        }

        /**
         * 跳过从给定左括号开始的配对括号段，返回闭括号之后的位置。
         */
        private int skipBalancedParens(int openIndex) {
            int depth = 0;
            for (int scan = openIndex; scan < tokens.size(); scan++) {
                Token token = tokens.get(scan);
                if (token.isComment()) {
                    continue;
                }
                if (token.text.equals("(")) {
                    depth++;
                } else if (token.text.equals(")")) {
                    depth--;
                    if (depth == 0) {
                        return scan + 1;
                    }
                }
            }
            return tokens.size();
        }

        /**
         * 词法切分：识别标识符、字面量、单字符符号与三种注释，并记录每个 token 的行号。
         */
        private static List<Token> tokenize(String source) {
            List<Token> tokens = new ArrayList<>();
            int length = source.length();
            int position = 0;
            int line = 1;
            int lineStart = 0;
            while (position < length) {
                char current = source.charAt(position);
                if (current == '\n') {
                    line++;
                    position++;
                    lineStart = position;
                    continue;
                }
                if (Character.isWhitespace(current)) {
                    position++;
                    continue;
                }
                if (current == '/' && position + 1 < length && source.charAt(position + 1) == '/') {
                    int start = position;
                    while (position < length && source.charAt(position) != '\n'
                            && source.charAt(position) != '\r') {
                        position++;
                    }
                    tokens.add(new Token(source.substring(start, position), TokenKind.LINE_COMMENT,
                            line, line, startsLine(source, lineStart, start)));
                    continue;
                }
                if (current == '/' && position + 1 < length && source.charAt(position + 1) == '*') {
                    int start = position;
                    int startLine = line;
                    int startLineOffset = lineStart;
                    boolean javadoc = position + 2 < length && source.charAt(position + 2) == '*'
                            && !(position + 3 < length && source.charAt(position + 3) == '/');
                    position += 2;
                    while (position + 1 < length
                            && !(source.charAt(position) == '*' && source.charAt(position + 1) == '/')) {
                        if (source.charAt(position) == '\n') {
                            line++;
                            lineStart = position + 1;
                        }
                        position++;
                    }
                    position = Math.min(position + 2, length);
                    tokens.add(new Token(source.substring(start, position),
                            javadoc ? TokenKind.JAVADOC : TokenKind.BLOCK_COMMENT,
                            startLine, line, startsLine(source, startLineOffset, start)));
                    continue;
                }
                if (current == '"' || current == '\'') {
                    int start = position;
                    int startLine = line;
                    char quote = current;
                    position++;
                    while (position < length && source.charAt(position) != quote) {
                        if (source.charAt(position) == '\\') {
                            position++;
                        }
                        if (position < length && source.charAt(position) == '\n') {
                            line++;
                            lineStart = position + 1;
                        }
                        position++;
                    }
                    position = Math.min(position + 1, length);
                    tokens.add(new Token(source.substring(start, position), TokenKind.LITERAL,
                            startLine, line, false));
                    continue;
                }
                if (Character.isJavaIdentifierStart(current)) {
                    int start = position;
                    position++;
                    while (position < length && Character.isJavaIdentifierPart(source.charAt(position))) {
                        position++;
                    }
                    tokens.add(new Token(source.substring(start, position), TokenKind.WORD,
                            line, line, false));
                    continue;
                }
                if (Character.isDigit(current)) {
                    int start = position;
                    position++;
                    while (position < length) {
                        char next = source.charAt(position);
                        if (Character.isLetterOrDigit(next) || next == '_' || next == '.') {
                            position++;
                        } else {
                            break;
                        }
                    }
                    tokens.add(new Token(source.substring(start, position), TokenKind.LITERAL,
                            line, line, false));
                    continue;
                }
                if (current == '-' && position + 1 < length && source.charAt(position + 1) == '>') {
                    tokens.add(new Token("->", TokenKind.SYMBOL, line, line, false));
                    position += 2;
                    continue;
                }
                if (current == ':' && position + 1 < length && source.charAt(position + 1) == ':') {
                    tokens.add(new Token("::", TokenKind.SYMBOL, line, line, false));
                    position += 2;
                    continue;
                }
                if (current == '.' && position + 2 < length && source.charAt(position + 1) == '.'
                        && source.charAt(position + 2) == '.') {
                    tokens.add(new Token("...", TokenKind.SYMBOL, line, line, false));
                    position += 3;
                    continue;
                }
                tokens.add(new Token(String.valueOf(current), TokenKind.SYMBOL, line, line, false));
                position++;
            }
            return tokens;
        }

        /**
         * 判断给定 token 是否位于所在行的行首（前面只有空白）。
         */
        private static boolean startsLine(String source, int lineStart, int tokenStart) {
            for (int i = lineStart; i < tokenStart; i++) {
                if (!Character.isWhitespace(source.charAt(i))) {
                    return false;
                }
            }
            return true;
        }
    }
}
