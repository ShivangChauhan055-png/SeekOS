package dev.seekos.extract;

import com.github.javaparser.JavaParser;
import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.ObjectCreationExpr;
import com.github.javaparser.ast.type.ClassOrInterfaceType;
import dev.seekos.extract.DocumentData.Symbol;

import java.util.*;

/** Syntax only. Never compile, load or run the indexed program. */
public final class JavaAnalyzer {
    private final Set<Symbol> symbols = new LinkedHashSet<>();

    public static DocumentData analyze(String source) {
        try {
            var config = new ParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21)
                    .setAttributeComments(false);
            var result = new JavaParser(config).parse(source);
            if (result.isSuccessful() && result.getResult().isPresent()) {
                var visitor = new JavaAnalyzer();
                result.getResult().get().walk(visitor::visit);
                return new DocumentData(DocumentData.State.OK, Set.copyOf(visitor.symbols), List.of());
            }
        } catch (RuntimeException | StackOverflowError invalidTree) {
            // A malformed or excessively nested source must never publish a partial AST.
        }
        return DocumentData.empty(DocumentData.State.JAVA_TEXT_ONLY);
    }

    private void visit(Node node) {
        switch (node) {
            case ClassOrInterfaceDeclaration n -> add(n.isInterface() ? "interface" : "class", n.getName());
            case EnumDeclaration n -> add("enum", n.getName());
            case RecordDeclaration n -> add("record", n.getName());
            case MethodDeclaration n -> add("method", n.getName());
            case ConstructorDeclaration n -> add("constructor", n.getName());
            case CompactConstructorDeclaration n -> add("constructor", n.getName());
            case MethodCallExpr n -> add("calls", n.getName());
            case ObjectCreationExpr n -> add("new", n.getType().getName());
            case VariableDeclarator n -> add("variable", n.getName());
            case ClassOrInterfaceType n -> {
                // For java.util.Map keep Map, not java and util. Generic arguments remain separate uses.
                if (!(n.getParentNode().orElse(null) instanceof ClassOrInterfaceType parent
                        && parent.getScope().orElse(null) == n)) {
                    add("uses", n.getName());
                }
            }
            case ImportDeclaration n -> {
                String name = n.getNameAsString() + (n.isAsterisk() ? ".*" : "");
                n.getBegin().ifPresent(p -> symbols.add(new Symbol("imports", name, p.line)));
            }
            default -> { }
        }
    }

    private void add(String kind, com.github.javaparser.ast.expr.SimpleName name) {
        name.getBegin().ifPresent(p -> symbols.add(new Symbol(kind, name.asString(), p.line)));
    }
}
