package app.morphe.extension.shared.patches.toolkit;

import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lock-free, thread-safe reflection cache with per-{@link Class} member buckets,
 * zero-allocation 0/1/2-parameter fast paths, and negative caching to eliminate
 * string churn and {@code NoSuch*} exception overhead on hot paths.
 *
 * <p>Uses {@link ConcurrentHashMap} instead of {@code ClassValue} for strict {@code minSdk = 23} compatibility.
 */
public final class ReflectionCache {

    private static final Object MISSING = new Object();
    private static final Field[] EMPTY_FIELDS = new Field[0];
    private static final Method[] EMPTY_METHODS = new Method[0];
    private static final Constructor<?>[] EMPTY_CONSTRUCTORS = new Constructor<?>[0];
    private static final ClassLoader SELF_CLASS_LOADER = ReflectionCache.class.getClassLoader();

    private static final ConcurrentHashMap<String, Object> DEFAULT_CLASS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ClassLoader, ConcurrentHashMap<String, Object>> LOADER_CLASS_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ClassLoader, ConcurrentHashMap<String, Object>> LOADED_ONLY_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, ClassMembers> MEMBERS_CACHE = new ConcurrentHashMap<>();

    private ReflectionCache() {}

    private static final class ClassMembers {
        final ConcurrentHashMap<String, Object> publicFields = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, Object> declaredFields = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, Object> hierarchyFields = new ConcurrentHashMap<>();

        final ConcurrentHashMap<String, Object> publicMethods0 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, Object> declaredMethods0 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, ConcurrentHashMap<Class<?>, Object>> publicMethods1 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, ConcurrentHashMap<Class<?>, Object>> declaredMethods1 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>>> publicMethods2 =
                new ConcurrentHashMap<>();
        final ConcurrentHashMap<String, ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>>> declaredMethods2 =
                new ConcurrentHashMap<>();
        final ConcurrentHashMap<MethodKey, Object> publicMethodsN = new ConcurrentHashMap<>();
        final ConcurrentHashMap<MethodKey, Object> declaredMethodsN = new ConcurrentHashMap<>();

        volatile Object publicCtor0;
        volatile Object declaredCtor0;
        final ConcurrentHashMap<Class<?>, Object> publicCtor1 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Class<?>, Object> declaredCtor1 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> publicCtor2 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> declaredCtor2 = new ConcurrentHashMap<>();
        final ConcurrentHashMap<ParamsKey, Object> publicCtorN = new ConcurrentHashMap<>();
        final ConcurrentHashMap<ParamsKey, Object> declaredCtorN = new ConcurrentHashMap<>();

        volatile Field[] declaredFieldsArray;
        volatile Method[] declaredMethodsArray;
        volatile Method[] publicMethodsArray;
        volatile Constructor<?>[] publicConstructorsArray;
        volatile Constructor<?>[] declaredConstructorsArray;
    }

    private static final class ParamsKey {
        final Class<?>[] params;
        final int hash;

        ParamsKey(Class<?>[] params) {
            this.params = params;
            this.hash = Arrays.hashCode(params);
        }

        ParamsKey copy() {
            return new ParamsKey(params.clone());
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof ParamsKey)) return false;
            ParamsKey other = (ParamsKey) obj;
            return hash == other.hash && Arrays.equals(params, other.params);
        }
    }

    private static final class MethodKey {
        final String name;
        final Class<?>[] params;
        final int hash;

        MethodKey(String name, Class<?>[] params) {
            this.name = name;
            this.params = params;
            this.hash = 31 * name.hashCode() + Arrays.hashCode(params);
        }

        MethodKey copy() {
            return new MethodKey(name, params.clone());
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof MethodKey)) return false;
            MethodKey other = (MethodKey) obj;
            return hash == other.hash && name.equals(other.name) && Arrays.equals(params, other.params);
        }
    }

    private static ClassMembers membersOf(Class<?> clazz) {
        ClassMembers members = MEMBERS_CACHE.get(clazz);
        if (members == null) {
            ClassMembers created = new ClassMembers();
            ClassMembers prev = MEMBERS_CACHE.putIfAbsent(clazz, created);
            members = prev != null ? prev : created;
        }
        return members;
    }

    private static <K> ConcurrentHashMap<K, Object> getOrCreateSubMap(
            ConcurrentHashMap<String, ConcurrentHashMap<K, Object>> parent, String key) {
        ConcurrentHashMap<K, Object> map = parent.get(key);
        if (map == null) {
            ConcurrentHashMap<K, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<K, Object> prev = parent.putIfAbsent(key, created);
            map = prev != null ? prev : created;
        }
        return map;
    }

    private static ConcurrentHashMap<Class<?>, Object> getOrCreateParam2Map(
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> parent, Class<?> p0) {
        ConcurrentHashMap<Class<?>, Object> map = parent.get(p0);
        if (map == null) {
            ConcurrentHashMap<Class<?>, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<Class<?>, Object> prev = parent.putIfAbsent(p0, created);
            map = prev != null ? prev : created;
        }
        return map;
    }

    private static ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> getOrCreateMethod2OuterMap(
            ConcurrentHashMap<String, ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>>> parent,
            String name) {
        ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> map = parent.get(name);
        if (map == null) {
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> prev = parent.putIfAbsent(name, created);
            map = prev != null ? prev : created;
        }
        return map;
    }

    private static ConcurrentHashMap<String, Object> getClassCache(
            ConcurrentHashMap<ClassLoader, ConcurrentHashMap<String, Object>> byLoader, ClassLoader loader) {
        ConcurrentHashMap<String, Object> map = byLoader.get(loader);
        if (map == null) {
            ConcurrentHashMap<String, Object> created = new ConcurrentHashMap<>();
            ConcurrentHashMap<String, Object> prev = byLoader.putIfAbsent(loader, created);
            map = prev != null ? prev : created;
        }
        return map;
    }

    private static void makeAccessible(AccessibleObject member) {
        if (member == null) return;
        try {
            member.setAccessible(true);
        } catch (RuntimeException ignored) {
            // Includes SecurityException and JDK 9+ InaccessibleObjectException on encapsulated platform types.
        }
    }

    private static void makeAccessibleAll(AccessibleObject[] members) {
        for (AccessibleObject member : members) {
            makeAccessible(member);
        }
    }

    private static boolean hasNullParam(Class<?>[] params) {
        for (Class<?> p : params) {
            if (p == null) return true;
        }
        return false;
    }

    // =========================================================================
    // Class lookups
    // =========================================================================

    public static Class<?> findClass(String className) throws ClassNotFoundException {
        return findClass(null, className);
    }

    public static Class<?> findClassOrNull(String className) {
        return findClassOrNull(null, className);
    }

    public static Class<?> findClass(ClassLoader loader, String className) throws ClassNotFoundException {
        Class<?> cls = resolveClass(loader, className, true);
        if (cls == null) {
            throw new ClassNotFoundException(className);
        }
        return cls;
    }

    public static Class<?> findClassOrNull(ClassLoader loader, String className) {
        try {
            return resolveClass(loader, className, false);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Loads a class via {@link ClassLoader#loadClass(String)} (without running static initializers)
     * with per-loader negative caching.
     */
    public static Class<?> loadClassOrNull(ClassLoader loader, String className) {
        if (className == null || className.isEmpty()) {
            return null;
        }
        if (loader == null) {
            return findClassOrNull(className);
        }
        ConcurrentHashMap<String, Object> cache = getClassCache(LOADED_ONLY_CACHE, loader);
        Object cached = cache.get(className);
        if (cached != null) {
            return cached == MISSING ? null : (Class<?>) cached;
        }
        try {
            Class<?> cls = loader.loadClass(className);
            cache.putIfAbsent(className, cls);
            return cls;
        } catch (Throwable t) {
            if (t instanceof ClassNotFoundException || t instanceof NoClassDefFoundError) {
                cache.putIfAbsent(className, MISSING);
            }
            return null;
        }
    }

    private static Class<?> resolveClass(ClassLoader loader, String className, boolean throwOnMissing)
            throws ClassNotFoundException {
        if (className == null || className.isEmpty()) {
            if (throwOnMissing) {
                throw new ClassNotFoundException(String.valueOf(className));
            }
            return null;
        }
        boolean useDefault = (loader == null || loader == SELF_CLASS_LOADER);
        ConcurrentHashMap<String, Object> cache = useDefault
                ? DEFAULT_CLASS_CACHE
                : getClassCache(LOADER_CLASS_CACHE, loader);
        Object cached = cache.get(className);
        if (cached != null) {
            if (cached == MISSING) {
                if (throwOnMissing) {
                    throw new ClassNotFoundException(className);
                }
                return null;
            }
            return (Class<?>) cached;
        }
        try {
            Class<?> cls = useDefault ? Class.forName(className) : Class.forName(className, true, loader);
            cache.putIfAbsent(className, cls);
            return cls;
        } catch (ClassNotFoundException e) {
            cache.putIfAbsent(className, MISSING);
            if (throwOnMissing) {
                throw e;
            }
            return null;
        } catch (Throwable t) {
            if (t instanceof NoClassDefFoundError) {
                cache.putIfAbsent(className, MISSING);
            }
            if (throwOnMissing) {
                throw new ClassNotFoundException(className, t);
            }
            return null;
        }
    }

    // =========================================================================
    // Field lookups
    // =========================================================================

    public static Field getField(Class<?> clazz, String name) throws NoSuchFieldException {
        Field f = resolveField(clazz, name, false);
        if (f == null) {
            throw new NoSuchFieldException(name);
        }
        return f;
    }

    public static Field getFieldOrNull(Class<?> clazz, String name) {
        return resolveField(clazz, name, false);
    }

    public static Field getDeclaredField(Class<?> clazz, String name) throws NoSuchFieldException {
        Field f = resolveField(clazz, name, true);
        if (f == null) {
            throw new NoSuchFieldException(name);
        }
        return f;
    }

    public static Field getDeclaredFieldOrNull(Class<?> clazz, String name) {
        return resolveField(clazz, name, true);
    }

    /**
     * Searches {@code clazz} and its superclasses (excluding {@link Object}) for a declared field,
     * caching both hits and misses on {@code clazz}.
     */
    public static Field findFieldInHierarchy(Class<?> clazz, String name) {
        if (clazz == null || name == null || name.isEmpty()) {
            return null;
        }
        ClassMembers members = membersOf(clazz);
        Object cached = members.hierarchyFields.get(name);
        if (cached != null) {
            return cached == MISSING ? null : (Field) cached;
        }
        for (Class<?> cur = clazz; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            Field f = getDeclaredFieldOrNull(cur, name);
            if (f != null) {
                members.hierarchyFields.putIfAbsent(name, f);
                return f;
            }
        }
        members.hierarchyFields.putIfAbsent(name, MISSING);
        return null;
    }

    private static Field resolveField(Class<?> clazz, String name, boolean declared) {
        if (clazz == null || name == null) {
            return null;
        }
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<String, Object> cache = declared ? members.declaredFields : members.publicFields;
        Object cached = cache.get(name);
        if (cached != null) {
            return cached == MISSING ? null : (Field) cached;
        }
        try {
            Field f = declared ? clazz.getDeclaredField(name) : clazz.getField(name);
            makeAccessible(f);
            cache.putIfAbsent(name, f);
            return f;
        } catch (NoSuchFieldException e) {
            cache.putIfAbsent(name, MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    // =========================================================================
    // Method lookups (0 / 1 / 2-param zero-alloc fast paths + varargs fallback)
    // =========================================================================

    public static Method getMethod(Class<?> clazz, String name) throws NoSuchMethodException {
        Method m = resolveMethod0(clazz, name, false);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getMethod(Class<?> clazz, String name, Class<?> p0) throws NoSuchMethodException {
        Method m = resolveMethod1(clazz, name, p0, false);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getMethod(Class<?> clazz, String name, Class<?> p0, Class<?> p1)
            throws NoSuchMethodException {
        Method m = resolveMethod2(clazz, name, p0, p1, false);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getMethod(Class<?> clazz, String name, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        Method m = resolveMethodVarargs(clazz, name, parameterTypes, false);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getMethodOrNull(Class<?> clazz, String name) {
        return resolveMethod0(clazz, name, false);
    }

    public static Method getMethodOrNull(Class<?> clazz, String name, Class<?> p0) {
        return resolveMethod1(clazz, name, p0, false);
    }

    public static Method getMethodOrNull(Class<?> clazz, String name, Class<?> p0, Class<?> p1) {
        return resolveMethod2(clazz, name, p0, p1, false);
    }

    public static Method getMethodOrNull(Class<?> clazz, String name, Class<?>... parameterTypes) {
        return resolveMethodVarargs(clazz, name, parameterTypes, false);
    }

    public static Method getDeclaredMethod(Class<?> clazz, String name) throws NoSuchMethodException {
        Method m = resolveMethod0(clazz, name, true);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getDeclaredMethod(Class<?> clazz, String name, Class<?> p0) throws NoSuchMethodException {
        Method m = resolveMethod1(clazz, name, p0, true);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getDeclaredMethod(Class<?> clazz, String name, Class<?> p0, Class<?> p1)
            throws NoSuchMethodException {
        Method m = resolveMethod2(clazz, name, p0, p1, true);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getDeclaredMethod(Class<?> clazz, String name, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        Method m = resolveMethodVarargs(clazz, name, parameterTypes, true);
        if (m == null) throw new NoSuchMethodException(name);
        return m;
    }

    public static Method getDeclaredMethodOrNull(Class<?> clazz, String name) {
        return resolveMethod0(clazz, name, true);
    }

    public static Method getDeclaredMethodOrNull(Class<?> clazz, String name, Class<?> p0) {
        return resolveMethod1(clazz, name, p0, true);
    }

    public static Method getDeclaredMethodOrNull(Class<?> clazz, String name, Class<?> p0, Class<?> p1) {
        return resolveMethod2(clazz, name, p0, p1, true);
    }

    public static Method getDeclaredMethodOrNull(Class<?> clazz, String name, Class<?>... parameterTypes) {
        return resolveMethodVarargs(clazz, name, parameterTypes, true);
    }

    private static Method resolveMethodVarargs(Class<?> clazz, String name, Class<?>[] parameterTypes, boolean declared) {
        if (parameterTypes == null || parameterTypes.length == 0) {
            return resolveMethod0(clazz, name, declared);
        }
        if (parameterTypes.length == 1) {
            return resolveMethod1(clazz, name, parameterTypes[0], declared);
        }
        if (parameterTypes.length == 2) {
            return resolveMethod2(clazz, name, parameterTypes[0], parameterTypes[1], declared);
        }
        return resolveMethodN(clazz, name, parameterTypes, declared);
    }

    private static Method resolveMethod0(Class<?> clazz, String name, boolean declared) {
        if (clazz == null || name == null) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<String, Object> cache = declared ? members.declaredMethods0 : members.publicMethods0;
        Object cached = cache.get(name);
        if (cached != null) {
            return cached == MISSING ? null : (Method) cached;
        }
        try {
            Method m = declared ? clazz.getDeclaredMethod(name) : clazz.getMethod(name);
            makeAccessible(m);
            cache.putIfAbsent(name, m);
            return m;
        } catch (NoSuchMethodException e) {
            cache.putIfAbsent(name, MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method resolveMethod1(Class<?> clazz, String name, Class<?> p0, boolean declared) {
        if (clazz == null || name == null || p0 == null) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<Class<?>, Object> byParam = getOrCreateSubMap(
                declared ? members.declaredMethods1 : members.publicMethods1, name);
        Object cached = byParam.get(p0);
        if (cached != null) {
            return cached == MISSING ? null : (Method) cached;
        }
        try {
            Method m = declared ? clazz.getDeclaredMethod(name, p0) : clazz.getMethod(name, p0);
            makeAccessible(m);
            byParam.putIfAbsent(p0, m);
            return m;
        } catch (NoSuchMethodException e) {
            byParam.putIfAbsent(p0, MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method resolveMethod2(Class<?> clazz, String name, Class<?> p0, Class<?> p1, boolean declared) {
        if (clazz == null || name == null || p0 == null || p1 == null) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<Class<?>, ConcurrentHashMap<Class<?>, Object>> outer = getOrCreateMethod2OuterMap(
                declared ? members.declaredMethods2 : members.publicMethods2, name);
        ConcurrentHashMap<Class<?>, Object> inner = getOrCreateParam2Map(outer, p0);
        Object cached = inner.get(p1);
        if (cached != null) {
            return cached == MISSING ? null : (Method) cached;
        }
        try {
            Method m = declared ? clazz.getDeclaredMethod(name, p0, p1) : clazz.getMethod(name, p0, p1);
            makeAccessible(m);
            inner.putIfAbsent(p1, m);
            return m;
        } catch (NoSuchMethodException e) {
            inner.putIfAbsent(p1, MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method resolveMethodN(Class<?> clazz, String name, Class<?>[] params, boolean declared) {
        if (clazz == null || name == null || hasNullParam(params)) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<MethodKey, Object> cache = declared ? members.declaredMethodsN : members.publicMethodsN;
        MethodKey lookup = new MethodKey(name, params);
        Object cached = cache.get(lookup);
        if (cached != null) {
            return cached == MISSING ? null : (Method) cached;
        }
        try {
            Method m = declared ? clazz.getDeclaredMethod(name, params) : clazz.getMethod(name, params);
            makeAccessible(m);
            cache.putIfAbsent(lookup.copy(), m);
            return m;
        } catch (NoSuchMethodException e) {
            cache.putIfAbsent(lookup.copy(), MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    // =========================================================================
    // Constructor lookups
    // =========================================================================

    public static Constructor<?> getConstructor(Class<?> clazz) throws NoSuchMethodException {
        Constructor<?> c = resolveConstructor0(clazz, false);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>()" : "<init>()");
        return c;
    }

    public static Constructor<?> getConstructor(Class<?> clazz, Class<?> p0) throws NoSuchMethodException {
        Constructor<?> c = resolveConstructor1(clazz, p0, false);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        return c;
    }

    public static Constructor<?> getConstructor(Class<?> clazz, Class<?> p0, Class<?> p1)
            throws NoSuchMethodException {
        Constructor<?> c = resolveConstructor2(clazz, p0, p1, false);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        return c;
    }

    public static Constructor<?> getConstructor(Class<?> clazz, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        Constructor<?> c = resolveConstructorVarargs(clazz, parameterTypes, false);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        return c;
    }

    public static Constructor<?> getConstructorOrNull(Class<?> clazz) {
        return resolveConstructor0(clazz, false);
    }

    public static Constructor<?> getConstructorOrNull(Class<?> clazz, Class<?> p0) {
        return resolveConstructor1(clazz, p0, false);
    }

    public static Constructor<?> getConstructorOrNull(Class<?> clazz, Class<?> p0, Class<?> p1) {
        return resolveConstructor2(clazz, p0, p1, false);
    }

    public static Constructor<?> getConstructorOrNull(Class<?> clazz, Class<?>... parameterTypes) {
        return resolveConstructorVarargs(clazz, parameterTypes, false);
    }

    public static Constructor<?> getDeclaredConstructor(Class<?> clazz) throws NoSuchMethodException {
        Constructor<?> c = resolveConstructor0(clazz, true);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>()" : "<init>()");
        return c;
    }

    public static Constructor<?> getDeclaredConstructor(Class<?> clazz, Class<?> p0) throws NoSuchMethodException {
        Constructor<?> c = resolveConstructor1(clazz, p0, true);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        return c;
    }

    public static Constructor<?> getDeclaredConstructor(Class<?> clazz, Class<?> p0, Class<?> p1)
            throws NoSuchMethodException {
        Constructor<?> c = resolveConstructor2(clazz, p0, p1, true);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        return c;
    }

    public static Constructor<?> getDeclaredConstructor(Class<?> clazz, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        Constructor<?> c = resolveConstructorVarargs(clazz, parameterTypes, true);
        if (c == null) throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        return c;
    }

    public static Constructor<?> getDeclaredConstructorOrNull(Class<?> clazz) {
        return resolveConstructor0(clazz, true);
    }

    public static Constructor<?> getDeclaredConstructorOrNull(Class<?> clazz, Class<?> p0) {
        return resolveConstructor1(clazz, p0, true);
    }

    public static Constructor<?> getDeclaredConstructorOrNull(Class<?> clazz, Class<?> p0, Class<?> p1) {
        return resolveConstructor2(clazz, p0, p1, true);
    }

    public static Constructor<?> getDeclaredConstructorOrNull(Class<?> clazz, Class<?>... parameterTypes) {
        return resolveConstructorVarargs(clazz, parameterTypes, true);
    }

    private static Constructor<?> resolveConstructorVarargs(
            Class<?> clazz, Class<?>[] parameterTypes, boolean declared) {
        if (parameterTypes == null || parameterTypes.length == 0) {
            return resolveConstructor0(clazz, declared);
        }
        if (parameterTypes.length == 1) {
            return resolveConstructor1(clazz, parameterTypes[0], declared);
        }
        if (parameterTypes.length == 2) {
            return resolveConstructor2(clazz, parameterTypes[0], parameterTypes[1], declared);
        }
        return resolveConstructorN(clazz, parameterTypes, declared);
    }

    private static Constructor<?> resolveConstructor0(Class<?> clazz, boolean declared) {
        if (clazz == null) return null;
        ClassMembers members = membersOf(clazz);
        Object cached = declared ? members.declaredCtor0 : members.publicCtor0;
        if (cached != null) {
            return cached == MISSING ? null : (Constructor<?>) cached;
        }
        try {
            Constructor<?> c = declared ? clazz.getDeclaredConstructor() : clazz.getConstructor();
            makeAccessible(c);
            if (declared) {
                members.declaredCtor0 = c;
            } else {
                members.publicCtor0 = c;
            }
            return c;
        } catch (NoSuchMethodException e) {
            if (declared) {
                members.declaredCtor0 = MISSING;
            } else {
                members.publicCtor0 = MISSING;
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Constructor<?> resolveConstructor1(Class<?> clazz, Class<?> p0, boolean declared) {
        if (clazz == null || p0 == null) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<Class<?>, Object> cache = declared ? members.declaredCtor1 : members.publicCtor1;
        Object cached = cache.get(p0);
        if (cached != null) {
            return cached == MISSING ? null : (Constructor<?>) cached;
        }
        try {
            Constructor<?> c = declared ? clazz.getDeclaredConstructor(p0) : clazz.getConstructor(p0);
            makeAccessible(c);
            cache.putIfAbsent(p0, c);
            return c;
        } catch (NoSuchMethodException e) {
            cache.putIfAbsent(p0, MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Constructor<?> resolveConstructor2(Class<?> clazz, Class<?> p0, Class<?> p1, boolean declared) {
        if (clazz == null || p0 == null || p1 == null) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<Class<?>, Object> inner = getOrCreateParam2Map(
                declared ? members.declaredCtor2 : members.publicCtor2, p0);
        Object cached = inner.get(p1);
        if (cached != null) {
            return cached == MISSING ? null : (Constructor<?>) cached;
        }
        try {
            Constructor<?> c = declared ? clazz.getDeclaredConstructor(p0, p1) : clazz.getConstructor(p0, p1);
            makeAccessible(c);
            inner.putIfAbsent(p1, c);
            return c;
        } catch (NoSuchMethodException e) {
            inner.putIfAbsent(p1, MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Constructor<?> resolveConstructorN(Class<?> clazz, Class<?>[] params, boolean declared) {
        if (clazz == null || hasNullParam(params)) return null;
        ClassMembers members = membersOf(clazz);
        ConcurrentHashMap<ParamsKey, Object> cache = declared ? members.declaredCtorN : members.publicCtorN;
        ParamsKey lookup = new ParamsKey(params);
        Object cached = cache.get(lookup);
        if (cached != null) {
            return cached == MISSING ? null : (Constructor<?>) cached;
        }
        try {
            Constructor<?> c = declared ? clazz.getDeclaredConstructor(params) : clazz.getConstructor(params);
            makeAccessible(c);
            cache.putIfAbsent(lookup.copy(), c);
            return c;
        } catch (NoSuchMethodException e) {
            cache.putIfAbsent(lookup.copy(), MISSING);
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    // =========================================================================
    // Bulk member array caches (callers must NOT mutate returned arrays)
    // =========================================================================

    public static Field[] getDeclaredFields(Class<?> clazz) {
        if (clazz == null) return EMPTY_FIELDS;
        ClassMembers members = membersOf(clazz);
        Field[] cached = members.declaredFieldsArray;
        if (cached == null) {
            try {
                cached = clazz.getDeclaredFields();
                makeAccessibleAll(cached);
            } catch (Throwable t) {
                cached = EMPTY_FIELDS;
            }
            members.declaredFieldsArray = cached;
        }
        return cached;
    }

    public static Method[] getDeclaredMethods(Class<?> clazz) {
        if (clazz == null) return EMPTY_METHODS;
        ClassMembers members = membersOf(clazz);
        Method[] cached = members.declaredMethodsArray;
        if (cached == null) {
            try {
                cached = clazz.getDeclaredMethods();
                makeAccessibleAll(cached);
            } catch (Throwable t) {
                cached = EMPTY_METHODS;
            }
            members.declaredMethodsArray = cached;
        }
        return cached;
    }

    public static Method[] getMethods(Class<?> clazz) {
        if (clazz == null) return EMPTY_METHODS;
        ClassMembers members = membersOf(clazz);
        Method[] cached = members.publicMethodsArray;
        if (cached == null) {
            try {
                cached = clazz.getMethods();
            } catch (Throwable t) {
                cached = EMPTY_METHODS;
            }
            members.publicMethodsArray = cached;
        }
        return cached;
    }

    public static Constructor<?>[] getConstructors(Class<?> clazz) {
        if (clazz == null) return EMPTY_CONSTRUCTORS;
        ClassMembers members = membersOf(clazz);
        Constructor<?>[] cached = members.publicConstructorsArray;
        if (cached == null) {
            try {
                cached = clazz.getConstructors();
            } catch (Throwable t) {
                cached = EMPTY_CONSTRUCTORS;
            }
            members.publicConstructorsArray = cached;
        }
        return cached;
    }

    public static Constructor<?>[] getDeclaredConstructors(Class<?> clazz) {
        if (clazz == null) return EMPTY_CONSTRUCTORS;
        ClassMembers members = membersOf(clazz);
        Constructor<?>[] cached = members.declaredConstructorsArray;
        if (cached == null) {
            try {
                cached = clazz.getDeclaredConstructors();
                makeAccessibleAll(cached);
            } catch (Throwable t) {
                cached = EMPTY_CONSTRUCTORS;
            }
            members.declaredConstructorsArray = cached;
        }
        return cached;
    }
}
