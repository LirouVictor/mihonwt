package ai.onnxruntime;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Runs a model through modelos.py, as ONNX Runtime for Android has no libraries for a computer. */
public class OrtSession implements AutoCloseable {
    private static final int BUFFER = 1 << 20;

    private final String path;

    OrtSession(String path) {
        this.path = path;
    }

    /** Only ogkalu's detector asks, for the type of its page sizes. */
    public Map<String, NodeInfo> getInputInfo() {
        TensorInfo sizes = new TensorInfo(
            new long[] {1, 2},
            OnnxJavaType.INT64,
            TensorInfo.OnnxTensorType.ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64
        );
        return Map.of("orig_target_sizes", new NodeInfo("orig_target_sizes", sizes));
    }

    public Result run(Map<String, ? extends OnnxTensorLike> inputs) {
        int port = Integer.parseInt(System.getenv("REPETIR_PORTA"));
        try (Socket socket = new Socket("127.0.0.1", port)) {
            DataOutputStream request =
                new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), BUFFER));
            request.writeUTF(path);
            request.writeInt(inputs.size());
            for (Map.Entry<String, ? extends OnnxTensorLike> input : inputs.entrySet()) {
                OnnxTensor tensor = (OnnxTensor) input.getValue();
                request.writeUTF(input.getKey());
                request.writeInt(tensor.type);
                request.writeInt(tensor.shape.length);
                for (long size : tensor.shape) request.writeInt((int) size);
                request.write(tensor.bytes);
            }
            request.flush();
            return read(new DataInputStream(new BufferedInputStream(socket.getInputStream(), BUFFER)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Result read(DataInputStream reply) throws IOException {
        Result result = new Result();
        int count = reply.readInt();
        for (int i = 0; i < count; i++) {
            String name = reply.readUTF();
            int type = reply.readInt();
            long[] shape = new long[reply.readInt()];
            int values = 1;
            for (int j = 0; j < shape.length; j++) {
                shape[j] = reply.readInt();
                values *= (int) shape[j];
            }
            byte[] bytes = new byte[values * (type == OnnxTensor.LONG ? Long.BYTES : Float.BYTES)];
            reply.readFully(bytes);
            result.values.put(name, new OnnxTensor(type, shape, bytes));
        }
        return result;
    }

    @Override
    public void close() {}

    public static class SessionOptions implements AutoCloseable {
        @Override
        public void close() {}
    }

    public static class Result implements AutoCloseable {
        private final Map<String, OnnxValue> values = new LinkedHashMap<>();

        public OnnxValue get(int index) {
            return new ArrayList<>(values.values()).get(index);
        }

        public Optional<OnnxValue> get(String name) {
            return Optional.ofNullable(values.get(name));
        }

        @Override
        public void close() {}
    }
}
