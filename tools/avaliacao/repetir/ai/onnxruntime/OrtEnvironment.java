package ai.onnxruntime;

public class OrtEnvironment implements AutoCloseable {
    private static final OrtEnvironment ENVIRONMENT = new OrtEnvironment();

    public static OrtEnvironment getEnvironment() {
        return ENVIRONMENT;
    }

    public OrtSession createSession(String path, OrtSession.SessionOptions options) {
        return new OrtSession(path);
    }

    @Override
    public void close() {}
}
