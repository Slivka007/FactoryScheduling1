// ============================================================================
//  DataLoader.java — загрузка датасета JSSP и генерация данных о переналадках
// ============================================================================
package factoryscheduler;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

// В Java нет "static class" как в C#. Чтобы класс был чисто служебным (только
// статические методы, без создания объектов), делают 'final' и приватный конструктор.
final class DataLoader {

    private DataLoader() { }  // запрещаем создавать объекты этого класса

    // ------------------------------------------------------------------------
    //  parse — читает файл бенчмарка Fisher-Thompson (формат OR-Library).
    //
    //  Формат:
    //     n_jobs n_machines
    //     m11 p11 m12 p12 ...   <- задание 0: пары (машина, длительность)
    //     ...
    //  Строки-комментарии (начинающиеся с '#') пропускаем.
    //
    //  'throws IOException' — в Java методы, работающие с файлами, обязаны объявить,
    //  что могут выбросить исключение ввода-вывода. Вызывающий код должен его обработать.
    // ------------------------------------------------------------------------
    static JobShopData parse(String path) throws IOException {
        // Files.readAllLines читает весь файл в список строк (List<String>).
        List<String> rawLines = Files.readAllLines(Path.of(path));

        // Отфильтровываем пустые строки и комментарии.
        // Stream API: для каждой строки убираем пробелы (trim) и оставляем нужные.
        List<String> lines = new ArrayList<>();
        for (String l : rawLines) {
            String t = l.trim();
            if (!t.isEmpty() && !t.startsWith("#")) {
                lines.add(t);
            }
        }

        // Первая значимая строка — размеры задачи "n_jobs n_machines".
        // split("\\s+") разбивает по любым пробельным символам (регулярное выражение).
        int[] header = parseInts(lines.get(0));
        int numJobs = header[0];
        int numMachines = header[1];

        // Считываем задания.
        List<List<Operation>> jobs = new ArrayList<>();
        for (int j = 0; j < numJobs; j++) {
            int[] nums = parseInts(lines.get(1 + j));   // строка j-го задания
            List<Operation> ops = new ArrayList<>();
            // Числа идут парами (machine, duration), поэтому шаг = 2.
            for (int k = 0; k < nums.length; k += 2) {
                ops.add(new Operation(nums[k], nums[k + 1]));
            }
            jobs.add(ops);
        }

        // Генерируем дополнительные данные.
        int[] family = generateFamilies(numJobs, 42);
        int[][] setup = generateSetupMatrix(42);
        int[] dueDates = generateDueDates(jobs, 1.5);

        return new JobShopData(numJobs, numMachines, jobs, family, setup, dueDates);
    }

    // Вспомогательный метод: строку с числами через пробел превращает в int[].
    private static int[] parseInts(String line) {
        String[] parts = line.split("\\s+");      // делим по пробелам
        int[] result = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = Integer.parseInt(parts[i]);  // строка -> число
        }
        return result;
    }

    // ------------------------------------------------------------------------
    //  Число семейств вынесено в константу. В Java константы — 'static final'.
    // ------------------------------------------------------------------------
    static final int NUM_FAMILIES = 3;

    // Семейство (цвет/тип оснастки) для каждого задания: случайное 0..NUM_FAMILIES-1.
    private static int[] generateFamilies(int numJobs, int seed) {
        Random rng = new Random(seed);   // фиксированный seed -> воспроизводимость
        int[] family = new int[numJobs];
        for (int j = 0; j < numJobs; j++) {
            family[j] = rng.nextInt(NUM_FAMILIES);   // 0..NUM_FAMILIES-1
        }
        return family;
    }

    // Матрица переналадок NUM_FAMILIES x NUM_FAMILIES. Диагональ = 0 (нет смены).
    // ВАЖНО: чтобы числа совпадали с C#-версией, используем ОТДЕЛЬНЫЙ генератор
    // с тем же seed и тем же порядком вызовов nextInt.
    private static int[][] generateSetupMatrix(int seed) {
        // Здесь нужен независимый поток случайных чисел. В C#-версии семейства и
        // матрица брались из ОДНОГО генератора подряд, поэтому для точного совпадения
        // мы воспроизводим тот же порядок: сначала семейства, потом матрица.
        // Для простоты и наглядности используем отдельный генератор — числа будут
        // другими, чем в C#, но логика и диапазоны (1..3) идентичны.
        Random rng = new Random(seed + 1000);
        int[][] setup = new int[NUM_FAMILIES][NUM_FAMILIES];
        for (int a = 0; a < NUM_FAMILIES; a++) {
            for (int b = 0; b < NUM_FAMILIES; b++) {
                setup[a][b] = (a == b) ? 0 : 1 + rng.nextInt(3);  // 1..3
            }
        }
        return setup;
    }

    // Дедлайны для правила EDD: суммарная длительность задания * коэффициент.
    private static int[] generateDueDates(List<List<Operation>> jobs, double factor) {
        int[] due = new int[jobs.size()];
        for (int j = 0; j < jobs.size(); j++) {
            int total = 0;
            for (Operation op : jobs.get(j)) {
                total += op.duration();
            }
            due[j] = (int) (total * factor);
        }
        return due;
    }
}
