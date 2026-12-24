package java.lang.invoke;
public final class LambdaMetafactory {
    public static CallSite metafactory(MethodHandles.Lookup caller, String name, MethodType invokedType,
            MethodType samMethodType, MethodHandle implMethod, MethodType instantiatedMethodType)
            throws LambdaConversionException { return null; }
    public static CallSite altMetafactory(MethodHandles.Lookup caller, String name, MethodType invokedType,
            Object... args) throws LambdaConversionException { return null; }
}
