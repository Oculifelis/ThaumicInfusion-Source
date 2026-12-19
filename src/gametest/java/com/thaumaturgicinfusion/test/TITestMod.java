package com.thaumaturgicinfusion.test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The dev-only test mod: every {@link GameTest} method in the test classes becomes a function GameTest. */
@Mod(TITestMod.ID)
public final class TITestMod {
    public static final String ID = "ti_test";
    private static final List<Class<?>> CLASSES = List.of(InfusionTests.class);
    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS = DeferredRegister.create(Registries.TEST_FUNCTION, ID);
    private static final Map<String, GameTest> TESTS = new LinkedHashMap<>();

    public TITestMod(IEventBus bus) {
        for (Class<?> clazz : CLASSES) {
            for (Method method : clazz.getDeclaredMethods()) {
                GameTest test = method.getAnnotation(GameTest.class);
                if (test == null || !Modifier.isStatic(method.getModifiers()))
                    continue;
                method.setAccessible(true);
                String name = (clazz.getSimpleName() + "." + method.getName()).toLowerCase(Locale.ROOT);
                TESTS.put(name, test);
                FUNCTIONS.register(name, () -> helper -> invoke(method, helper));
            }
        }
        FUNCTIONS.register(bus);
        bus.addListener(TITestMod::onRegisterTests);
    }

    private static void invoke(Method method, GameTestHelper helper) {
        try {
            method.invoke(null, helper);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime)
                throw runtime;
            if (e.getCause() instanceof Error error)
                throw error;
            throw new RuntimeException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    private static void onRegisterTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env =
                event.registerEnvironment(id("default"), new TestEnvironmentDefinition.AllOf(List.of()));
        TESTS.forEach((name, test) -> event.registerTest(Identifier.fromNamespaceAndPath(ID, name), new FunctionGameTestInstance(
                ResourceKey.create(Registries.TEST_FUNCTION, id(name)),
                new TestData<>(env, Identifier.fromNamespaceAndPath(ID, test.template()), test.timeoutTicks(), 0, true))));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }
}
