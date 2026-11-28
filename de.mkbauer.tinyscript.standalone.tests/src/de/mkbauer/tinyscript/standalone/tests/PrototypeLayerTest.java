package de.mkbauer.tinyscript.standalone.tests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.mkbauer.tinyscript.interpreter.TinyscriptTypeError;

/**
 * No silent failures in the prototype layer (TODO.md, language review of 2026-11-28): __proto__
 * can be read, not written; property descriptors have no getters or setters and default to
 * false as in Javascript. Each case runs in both backends, so that they do not drift apart again.
 */
public class PrototypeLayerTest extends TinyscriptTranspilerTestBase {

    private static final String NO_PROTO = "__proto__ cannot be changed: to make an object with a prototype, use Object.create(proto)";

    private String onlyError(String code) {
        List<String> errors = reportedErrors(code);
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0).replaceFirst("^\\d+:\\d+: ", "");
    }

    @Test
    public void testProtoCanBeReadButNotWritten() {
        assertEquals(NO_PROTO, onlyError("const a = {};\nconst b = {};\nb.__proto__ = a;"));
        assertEquals(NO_PROTO, onlyError("const a = {};\nconst b = {};\nb[\"__proto__\"] = a;"));
        assertEquals(NO_PROTO, onlyError("const a = {};\nconst b = { __proto__: a };"));
        assertEquals(NO_PROTO, onlyError("const a = {};\nconst b = { \"__proto__\": a, x: 1 };"));
        // Where only the run shows the key
        assertEquals(NO_PROTO, assertSameFailure(TinyscriptTypeError.class,
                "const a = {};\nconst b = {};\nconst key = \"__proto__\";\nb[key] = a;").getMessage());
        // Reading gives the prototype, as in Javascript; it is no own property
        String code = "class P { }\nconst p = new P();\nconst o = { x: 1 };\n"
                + "print(p.__proto__ == P.prototype, o.__proto__ == Object.prototype, Object.prototype.__proto__);\n"
                + "print(o.hasOwnProperty(\"__proto__\"), Object.getOwnPropertyNames(o), Object.keys(o), o);\n"
                + "const child = Object.create(o);\nprint(child.__proto__ == o, child.x);";
        assertSameOutput("true true null\nfalse [\"x\"] [\"x\"] {x: 1}\ntrue 1\n", code);
    }

    @Test
    public void testKeysWithUnderscoresAreOwnPropertyNames() {
        assertSameOutput("[\"__x\", \"y\"] [\"__x\", \"y\"]\n",
                "const o = {};\no.__x = 1;\no.y = 2;\nprint(Object.getOwnPropertyNames(o), Object.keys(o));");
    }

    @Test
    public void testJsonMayHaveAKeyNamedProto() {
        // As in Javascript, an own property like any other, not the prototype
        assertSameOutput("[\"__proto__\", \"a\"] 1 true\n",
                "const j = JSON.parse(\"{\\\"__proto__\\\": 1, \\\"a\\\": 2}\");\n"
                        + "print(Object.keys(j), j.__proto__, Object.getPrototypeOf(j) == Object.prototype);");
    }

    @Test
    public void testDefinePropertyDefaultsToFalse() {
        String code = "const o = {};\nObject.defineProperty(o, \"x\", { value: 1 });\n"
                + "print(o, Object.keys(o), o.x, Object.getOwnPropertyDescriptor(o, \"x\"));\n"
                + "Object.defineProperty(o, \"y\", { value: 2, enumerable: true, writable: true, configurable: true });\n"
                + "o.y = 3;\nprint(o, Object.getOwnPropertyDescriptor(o, \"y\"));";
        assertSameOutput("{} [] 1 {value: 1, writable: false, enumerable: false, configurable: false}\n"
                + "{y: 3} {value: 3, writable: true, enumerable: true, configurable: true}\n", code);
        assertSameFailure(TinyscriptTypeError.class, "const o = {};\nObject.defineProperty(o, \"x\", { value: 1 });\no.x = 2;");
    }

    @Test
    public void testRedefiningKeepsTheAttributesThatAreLeftOut() {
        // As in Javascript: { value: 2 } changes only the value of an existing property
        String code = "const p = { x: 1 };\nObject.defineProperty(p, \"x\", { value: 2 });\np.x = 3;\n"
                + "print(p, Object.getOwnPropertyDescriptor(p, \"x\"));";
        assertSameOutput("{x: 3} {value: 3, writable: true, enumerable: true, configurable: true}\n", code);
    }

    @Test
    public void testNoGettersAndSetters() {
        String message = "Object.defineProperty has no getters and setters (as classes and object literals): write a method";
        assertEquals(message, assertSameFailure(TinyscriptTypeError.class,
                "const o = {};\nObject.defineProperty(o, \"x\", { get: function () { return 42; } });\nprint(o.x);").getMessage());
        assertEquals(message, assertSameFailure(TinyscriptTypeError.class,
                "const o = {};\nObject.defineProperty(o, \"x\", { set: function (v) { } });").getMessage());
    }
}
