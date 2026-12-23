package ai.onnxruntime;

import java.lang.reflect.Array;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;

/** A tensor as it goes to and comes from modelos.py, its values in big-endian bytes. */
public class OnnxTensor extends OnnxTensorLike {
    static final int FLOAT = 0;
    static final int LONG = 1;
    static final int INT = 2;

    final int type;
    final long[] shape;
    final byte[] bytes;

    OnnxTensor(int type, long[] shape, byte[] bytes) {
        this.type = type;
        this.shape = shape;
        this.bytes = bytes;
    }

    public static OnnxTensor createTensor(OrtEnvironment environment, FloatBuffer values, long[] shape) {
        ByteBuffer bytes = ByteBuffer.allocate(values.remaining() * Float.BYTES);
        bytes.asFloatBuffer().put(values.duplicate());
        return new OnnxTensor(FLOAT, shape, bytes.array());
    }

    public static OnnxTensor createTensor(OrtEnvironment environment, LongBuffer values, long[] shape) {
        ByteBuffer bytes = ByteBuffer.allocate(values.remaining() * Long.BYTES);
        bytes.asLongBuffer().put(values.duplicate());
        return new OnnxTensor(LONG, shape, bytes.array());
    }

    public static OnnxTensor createTensor(OrtEnvironment environment, IntBuffer values, long[] shape) {
        ByteBuffer bytes = ByteBuffer.allocate(values.remaining() * Integer.BYTES);
        bytes.asIntBuffer().put(values.duplicate());
        return new OnnxTensor(INT, shape, bytes.array());
    }

    public FloatBuffer getFloatBuffer() {
        float[] values = new float[bytes.length / Float.BYTES];
        ByteBuffer.wrap(bytes).asFloatBuffer().get(values);
        return FloatBuffer.wrap(values);
    }

    @Override
    public Object getValue() {
        return nested(0, ByteBuffer.wrap(bytes));
    }

    private Object nested(int dimension, ByteBuffer left) {
        int size = (int) shape[dimension];
        if (dimension == shape.length - 1) {
            if (type == LONG) {
                long[] row = new long[size];
                for (int i = 0; i < size; i++) row[i] = left.getLong();
                return row;
            }
            float[] row = new float[size];
            for (int i = 0; i < size; i++) row[i] = left.getFloat();
            return row;
        }
        Class<?> rowClass = type == LONG ? long.class : float.class;
        for (int i = dimension + 1; i < shape.length; i++) rowClass = rowClass.arrayType();
        Object[] rows = (Object[]) Array.newInstance(rowClass, size);
        for (int i = 0; i < size; i++) rows[i] = nested(dimension + 1, left);
        return rows;
    }
}
