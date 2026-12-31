package ru.erdc.isup.supportbot.knowledge.service;

import java.util.List;
import ru.erdc.isup.supportbot.ai.exception.ProviderException;

/** Проверяет embeddings и преобразует их к текстовому формату pgvector. */
public final class EmbeddingVectors {

    private EmbeddingVectors() {
    }

    /** Отклоняет неполный набор, неверную размерность и некорректные координаты. */
    public static void validate(List<float[]> vectors, int expectedCount, int expectedDimensions) {
        if (vectors == null || vectors.size() != expectedCount) {
            throw ProviderException.invalidResponse("Провайдер вернул некорректные векторы");
        }
        for (float[] vector : vectors) {
            if (vector == null || vector.length != expectedDimensions) {
                throw ProviderException.invalidResponse("Провайдер вернул некорректные векторы");
            }
            double norm = 0;
            for (float coordinate : vector) {
                if (!Float.isFinite(coordinate)) {
                    throw ProviderException.invalidResponse("Провайдер вернул некорректные векторы");
                }
                norm += coordinate * coordinate;
            }
            if (!Double.isFinite(norm) || norm <= 0) {
                throw ProviderException.invalidResponse("Провайдер вернул некорректные векторы");
            }
        }
    }

    /** Возвращает вектор в формате, принимаемом CAST(... AS vector). */
    public static String toPgVector(float[] vector) {
        StringBuilder value = new StringBuilder("[");
        for (int index = 0; index < vector.length; index++) {
            if (index > 0) {
                value.append(',');
            }
            value.append(Float.toString(vector[index]));
        }
        return value.append(']').toString();
    }
}
