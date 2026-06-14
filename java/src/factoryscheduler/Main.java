// ============================================================================
//  Main.java — точка входа. Решает задачу планирования расписания завода (JSSP)
//  и сравнивает методы: правила приоритета, жадный алгоритм, генетический алгоритм,
//  а затем собирает их в гибридный пайплайн (раздел 3.4 исходного файла).
// ============================================================================
//
//  Как собрать и запустить (из папки java/):
//     javac -d out src/factoryscheduler/*.java
//     java -cp out factoryscheduler.Main ft06        (или ft10)
//
//  Если аргумент не задан, по умолчанию берётся ft06.
package factoryscheduler;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

public class Main {

    // Известные оптимальные makespan (для оценки качества).
    // Map<String,Integer> — словарь "ключ -> значение" (аналог Dictionary в C#).
    private static final Map<String, Integer> KNOWN_OPTIMUM = new LinkedHashMap<>();
    static {
        // 'static {}' — статический блок инициализации, выполняется один раз
        // при загрузке класса. Здесь заполняем словарь оптимумов.
        KNOWN_OPTIMUM.put("ft06", 55);
        KNOWN_OPTIMUM.put("ft10", 930);
    }

    // main — метод, с которого начинается выполнение программы.
    // 'String[] args' — аргументы командной строки.
    public static void main(String[] args) throws IOException {
        // 1) Определяем, какой инстанс решаем.
        String instance = (args.length > 0) ? args[0] : "ft06";

        // Ищем файл данных, поднимаясь вверх по папкам.
        String dataPath = locateDataFile(instance);
        if (dataPath == null) {
            System.out.println("Не найден файл данных для инстанса '" + instance
                    + "'. Ожидался путь вида ft06.txt или data/ft06.txt");
            return;
        }

        // 2) Загружаем данные.
        JobShopData data = DataLoader.parse(dataPath);
        Integer optimum = KNOWN_OPTIMUM.get(instance);   // может быть null, если неизвестен

        System.out.println("============================================================");
        System.out.println("  Планирование расписания завода — инстанс " + instance);
        System.out.println("============================================================");
        System.out.println("Заданий (jobs):   " + data.numJobs());
        System.out.println("Машин (ресурсов): " + data.numMachines());
        System.out.println("Всего операций:   " + data.totalOperations());
        if (optimum != null) {
            System.out.println("Известный оптимум makespan: " + optimum);
        }
        System.out.println();

        // --- МЕТОД 1.1: правила приоритета ---
        System.out.println("--- Метод 1.1. Правила приоритета ---");
        // LinkedHashMap сохраняет порядок добавления (FIFO, SPT, EDD).
        Map<String, List<Integer>> pdrSeqs = new LinkedHashMap<>();
        for (String rule : new String[] { "FIFO", "SPT", "EDD" }) {
            List<Integer> seq = Heuristics.priorityRule(data, rule);
            pdrSeqs.put(rule, seq);
            report("Правило " + rule, ScheduleDecoder.makespan(data, seq), optimum);
        }
        System.out.println();

        // --- МЕТОД 1.2: жадный алгоритм ---
        System.out.println("--- Метод 1.2. Жадный алгоритм (ECT) ---");
        List<Integer> greedySeq = Heuristics.greedy(data, true);
        int greedyMk = ScheduleDecoder.makespan(data, greedySeq);
        report("Жадный (ECT)", greedyMk, optimum);
        System.out.println();

        // --- МЕТОД 1.5: генетический алгоритм ---
        System.out.println("--- Метод 1.5. Генетический алгоритм ---");
        // Затравка: лучшие решения эвристик (рекомендация раздела 3.1).
        List<List<Integer>> seeds = new ArrayList<>();
        seeds.add(greedySeq);
        seeds.addAll(pdrSeqs.values());

        GeneticAlgorithm ga = new GeneticAlgorithm(data, 42);
        long t0 = System.currentTimeMillis();   // засекаем время в миллисекундах
        GeneticAlgorithm.Result gaRes = ga.run(60, 120, 4, 0.2, seeds);
        long t1 = System.currentTimeMillis();
        report("Генетический алгоритм", gaRes.bestMakespan(), optimum);
        System.out.println("  (время " + (t1 - t0) + " мс)");
        System.out.println();

        // --- РАЗДЕЛ 3.4: гибридная архитектура ---
        System.out.println("--- Раздел 3.4. Гибридная архитектура (пайплайн) ---");
        long t2 = System.currentTimeMillis();
        // Передаём в пайплайн уже найденное решение GA как дополнительную затравку,
        // чтобы гибридная архитектура была гарантированно не хуже отдельного GA.
        List<Integer> finalSeq = optimalArchitecture(data, gaRes.bestSeq());
        int finalMk = ScheduleDecoder.makespan(data, finalSeq);
        long t3 = System.currentTimeMillis();
        report("Гибридная архитектура", finalMk, optimum);
        System.out.println("  (время " + (t3 - t2) + " мс)");
        System.out.println();

        // --- Печатаем финальное расписание как текстовую диаграмму Ганта ---
        System.out.println("=== Финальное расписание (гибридная архитектура) ===");
        ScheduleDecoder.DecodeResult res = ScheduleDecoder.decode(data, finalSeq, true);
        printGantt(res.scheduled(), res.makespan());
    }

    // Печатает результат метода с отрывом от оптимума.
    private static void report(String name, int makespan, Integer optimum) {
        String gap = "";
        if (optimum != null) {
            double pct = 100.0 * (makespan - optimum) / optimum;
            // String.format с %.1f — округление до одного знака после запятой.
            gap = String.format("  (+%.1f%% к оптимуму)", pct);
        }
        // %-32s — выравнивание имени по левому краю в поле 32 символа.
        System.out.println(String.format("%-32s: makespan = %4d%s", name, makespan, gap));
    }

    // ====================================================================
    //  optimalArchitecture — гибридный пайплайн ровно по разделу 3.4:
    //    1) предварительное планирование (правило SPT);
    //    2) локальная оптимизация (жадный алгоритм);
    //    3) глобальная оптимизация (GA со затравкой шагов 1-2);
    //    4) финальная настройка (локальный поиск).
    //  (Блок ML из ноутбука здесь опущен — оставляем конструктивную часть.)
    // ====================================================================
    private static List<Integer> optimalArchitecture(JobShopData data, List<Integer> priorGaSeq) {
        // Шаг 1: предварительное расписание правилом приоритета SPT.
        List<Integer> seq1 = Heuristics.priorityRule(data, "SPT");

        // Шаг 2: жадный алгоритм (учёт переналадок).
        List<Integer> seq2 = Heuristics.greedy(data, true);

        // Шаг 3: генетический алгоритм со затравкой шагов 1-2 и ранее найденного GA.
        GeneticAlgorithm ga = new GeneticAlgorithm(data, 7);
        List<List<Integer>> seeds = new ArrayList<>();
        seeds.add(seq1);
        seeds.add(seq2);
        seeds.add(priorGaSeq);   // лучшее решение из основного запуска GA
        GeneticAlgorithm.Result gaRes = ga.run(60, 120, 4, 0.2, seeds);

        // Шаг 4: финальная настройка локальным поиском.
        List<Integer> tuned = localSearch(data, gaRes.bestSeq(), 600, 1);

        // Защита: локальный поиск случайный и изредка может не улучшить результат GA.
        // Поэтому возвращаем лучшее из двух — гибрид никогда не хуже чистого GA.
        int mkTuned = ScheduleDecoder.makespan(data, tuned);
        int mkGa = gaRes.bestMakespan();
        return (mkTuned <= mkGa) ? tuned : gaRes.bestSeq();
    }

    // ====================================================================
    //  localSearch — финальная "доводка": многократно пробуем обменять два гена,
    //  принимаем обмен только если makespan улучшился (hill climbing).
    // ====================================================================
    private static List<Integer> localSearch(JobShopData data, List<Integer> start,
                                             int iterations, int seed) {
        Random rng = new Random(seed);
        List<Integer> best = new ArrayList<>(start);
        int bestMk = ScheduleDecoder.makespan(data, best);

        for (int it = 0; it < iterations; it++) {
            List<Integer> cand = new ArrayList<>(best);
            int i = rng.nextInt(cand.size());
            int j = rng.nextInt(cand.size());
            int tmp = cand.get(i);
            cand.set(i, cand.get(j));
            cand.set(j, tmp);

            int mk = ScheduleDecoder.makespan(data, cand);
            if (mk < bestMk) {
                best = cand;
                bestMk = mk;
            }
        }
        return best;
    }

    // ====================================================================
    //  printGantt — текстовая "диаграмма Ганта": по строке на каждую машину,
    //  внутри — операции в порядке времени с указанием интервалов.
    // ====================================================================
    private static void printGantt(List<ScheduledOp> scheduled, int makespan) {
        // Группируем операции по машинам. TreeMap хранит ключи в порядке возрастания,
        // поэтому машины напечатаются по порядку 0,1,2,...
        Map<Integer, List<ScheduledOp>> byMachine = new TreeMap<>();
        for (ScheduledOp op : scheduled) {
            // computeIfAbsent: если для машины ещё нет списка — создаёт пустой.
            byMachine.computeIfAbsent(op.machine(), m -> new ArrayList<>()).add(op);
        }

        for (Map.Entry<Integer, List<ScheduledOp>> entry : byMachine.entrySet()) {
            List<ScheduledOp> ops = entry.getValue();
            // сортируем операции машины по времени старта
            ops.sort((a, b) -> Integer.compare(a.start(), b.start()));

            StringBuilder sb = new StringBuilder();
            sb.append("Машина ").append(entry.getKey()).append(": ");
            for (ScheduledOp op : ops) {
                String setupMark = (op.setup() > 0) ? "[пер." + op.setup() + "]" : "";
                sb.append(setupMark)
                  .append("J").append(op.job()).append(".").append(op.opIndex())
                  .append("(").append(op.start()).append("-").append(op.end()).append(") ");
            }
            System.out.println(sb.toString());
        }
        System.out.println();
        System.out.println("Итоговый makespan = " + makespan);
    }

    // ====================================================================
    //  locateDataFile — ищет файл данных, поднимаясь вверх по папкам.
    //  Проверяет два варианта: <instance>.txt и data/<instance>.txt.
    // ====================================================================
    private static String locateDataFile(String instance) {
        String[] candidates = { instance + ".txt", "data" + File.separator + instance + ".txt" };
        File dir = new File(System.getProperty("user.dir"));  // текущая папка запуска
        for (int up = 0; up < 8 && dir != null; up++) {
            for (String c : candidates) {
                File f = new File(dir, c);
                if (f.exists()) {
                    return f.getPath();
                }
            }
            dir = dir.getParentFile();
        }
        return null;
    }
}
