package lx.splitaim;

/**
 * Los N elementos mas cercanos de los que se le ofrecen, sin ordenar y sin crear objetos. Deja revisar
 * la lista entera de zombies con cuentas baratas y gastar en huesos y linea de vision solo en estos.
 */
final class Nearest<T> {
    private final Object[] items;
    private final float[] distances;
    private int size;
    private int farthest;

    Nearest(int capacity) {
        items = new Object[capacity];
        distances = new float[capacity];
    }

    void offer(T item, float distance) {
        if (size < items.length) {
            items[size] = item;
            distances[size] = distance;
            if (distance > distances[farthest]) farthest = size;
            size++;
        } else if (distance < distances[farthest]) {
            items[farthest] = item;
            distances[farthest] = distance;
            for (int i = 0; i < size; ++i) if (distances[i] > distances[farthest]) farthest = i;
        }
    }

    int size() { return size; }

    @SuppressWarnings("unchecked")
    T get(int i) { return (T) items[i]; }

    /** Suelta las referencias: no retener zombies de un frame al otro. */
    void clear() {
        java.util.Arrays.fill(items, 0, size, null);
        size = 0;
        farthest = 0;
    }
}
