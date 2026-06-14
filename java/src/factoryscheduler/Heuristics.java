// ============================================================================
//  Heuristics.java — быстрые эвристики: правила приоритета (1.1) и жадный (1.2)
// ============================================================================
package factoryscheduler;

import java.util.ArrayList;
import java.util.List;

final class Heuristics {

    private Heuristics() { }

    // ====================================================================
    //  МЕТОД 1.1 — Правила приоритета (FIFO, SPT, EDD)
    //
    //  Строим расписание пошагово. На каждом шаге среди заданий с оставшимися
    //  операциями выбираем ОДНО по правилу:
    //    FIFO — задание, которое раньше всех освободилось;
    //    SPT  — операция с наименьшей длительностью;
    //    EDD  — задание с самым ранним дедлайном.
    // ====================================================================
    static List<Integer> priorityRule(JobShopData data, String rule) {
        int n = data.numJobs();
        int[] nextOp = new int[n];
        int[] jobReady = new int[n];
        int[] machineReady = new int[data.numMachines()];
        List<Integer> seq = new ArrayList<>();

        int totalOps = data.totalOperations();
        for (int step = 0; step < totalOps; step++) {

            // Среди всех заданий ищем лучшего кандидата по правилу.
            // Мы не используем Stream здесь намеренно — обычный цикл нагляднее
            // для новичка и не требует лямбд с захватом изменяемых переменных.
            int chosen = -1;
            double bestKey = Double.MAX_VALUE;

            for (int j = 0; j < n; j++) {
                if (nextOp[j] >= data.jobs().get(j).size()) {
                    continue;  // у задания не осталось операций
                }
                double key = priorityKey(data, rule, j, nextOp, jobReady);
                // при равенстве ключей предпочитаем меньший номер задания (стабильность)
                if (key < bestKey || (key == bestKey && (chosen == -1 || j < chosen))) {
                    bestKey = key;
                    chosen = j;
                }
            }

            // "Исполняем" выбранную операцию, чтобы обновить готовности.
            int idx = nextOp[chosen];
            Operation chosenOp = data.jobs().get(chosen).get(idx);
            int start = Math.max(jobReady[chosen], machineReady[chosenOp.machine()]);
            int end = start + chosenOp.duration();
            nextOp[chosen]++;
            jobReady[chosen] = end;
            machineReady[chosenOp.machine()] = end;
            seq.add(chosen);
        }
        return seq;
    }

    // Возвращает "ключ приоритета" задания j: чем МЕНЬШЕ, тем выше приоритет.
    private static double priorityKey(JobShopData data, String rule, int j,
                                      int[] nextOp, int[] jobReady) {
        Operation op = data.jobs().get(j).get(nextOp[j]);
        // 'switch' по строке (классический синтаксис с case/return — работает во всех версиях Java).
        switch (rule) {
            case "FIFO": return jobReady[j];          // кто раньше освободился
            case "SPT":  return op.duration();        // самая короткая операция
            case "EDD":  return data.dueDates()[j];   // самый ранний дедлайн
            default: throw new IllegalArgumentException("Неизвестное правило: " + rule);
        }
    }

    // ====================================================================
    //  МЕТОД 1.2 — Жадный алгоритм (ECT, Earliest Completion Time)
    //
    //  На каждом шаге РЕАЛЬНО вычисляем время завершения каждой готовой операции
    //  (с учётом переналадки) и выбираем ту, что закончится раньше всех.
    // ====================================================================
    static List<Integer> greedy(JobShopData data, boolean useSetup) {
        int n = data.numJobs();
        int[] nextOp = new int[n];
        int[] jobReady = new int[n];
        int[] machineReady = new int[data.numMachines()];
        int[] machineLastFamily = new int[data.numMachines()];
        java.util.Arrays.fill(machineLastFamily, -1);

        List<Integer> seq = new ArrayList<>();
        int totalOps = data.totalOperations();

        for (int step = 0; step < totalOps; step++) {
            int bestJob = -1;
            int bestEnd = Integer.MAX_VALUE;   // самое большое значение int
            int bestMachine = -1;

            for (int j = 0; j < n; j++) {
                if (nextOp[j] >= data.jobs().get(j).size()) {
                    continue;
                }
                Operation op = data.jobs().get(j).get(nextOp[j]);
                int machine = op.machine();

                int setup = 0;
                if (useSetup && machineLastFamily[machine] != -1) {
                    setup = data.setupMatrix()[machineLastFamily[machine]][data.jobFamily()[j]];
                }
                int start = Math.max(jobReady[j], machineReady[machine] + setup);
                int end = start + op.duration();

                // Жадный критерий: минимальное время завершения.
                if (end < bestEnd) {
                    bestEnd = end;
                    bestJob = j;
                    bestMachine = machine;
                }
            }

            // Фиксируем выбранную операцию.
            nextOp[bestJob]++;
            jobReady[bestJob] = bestEnd;
            machineReady[bestMachine] = bestEnd;
            machineLastFamily[bestMachine] = data.jobFamily()[bestJob];
            seq.add(bestJob);
        }
        return seq;
    }
}
