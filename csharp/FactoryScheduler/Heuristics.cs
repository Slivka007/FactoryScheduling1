// ============================================================================
//  Heuristics.cs — быстрые эвристики: правила приоритета (1.1) и жадный алгоритм (1.2)
// ============================================================================
using System;
using System.Collections.Generic;
using System.Linq;

namespace FactoryScheduler
{
    public static class Heuristics
    {
        // ====================================================================
        //  МЕТОД 1.1 — Правила приоритета (FIFO, SPT, EDD)
        //
        //  Строим расписание пошагово. На каждом шаге смотрим, какие задания ещё
        //  имеют невыполненные операции, и выбираем ОДНО по правилу:
        //    FIFO — задание, которое раньше всех освободилось;
        //    SPT  — операция с наименьшей длительностью;
        //    EDD  — задание с самым ранним дедлайном.
        // ====================================================================
        public static List<int> PriorityRule(JobShopData data, string rule)
        {
            int n = data.NumJobs;
            int[] nextOp = new int[n];
            int[] jobReady = new int[n];
            int[] machineReady = new int[data.NumMachines];
            var seq = new List<int>();

            int totalOps = data.TotalOperations();
            for (int step = 0; step < totalOps; step++)
            {
                // Кандидаты — задания с оставшимися операциями.
                // Enumerable.Range(0, n) создаёт последовательность 0,1,...,n-1.
                var candidates = Enumerable.Range(0, n)
                    .Where(j => nextOp[j] < data.Jobs[j].Count)
                    .ToList();

                // Выбираем лучшего кандидата по правилу.
                // Локальная функция Key(j) возвращает "ключ сортировки" для задания j:
                // чем МЕНЬШЕ ключ, тем выше приоритет.
                int chosen = candidates
                    .OrderBy(j => Key(j))
                    .ThenBy(j => j)        // при равенстве — по номеру задания (стабильность)
                    .First();

                // Локальная функция (объявлена внутри метода) — видит nextOp, jobReady и т.д.
                double Key(int j)
                {
                    int opIdx = nextOp[j];
                    Operation op = data.Jobs[j][opIdx];
                    switch (rule)
                    {
                        case "FIFO": return jobReady[j];        // кто раньше освободился
                        case "SPT":  return op.Duration;        // самая короткая операция
                        case "EDD":  return data.DueDates[j];   // самый ранний дедлайн
                        default: throw new ArgumentException("Неизвестное правило: " + rule);
                    }
                }

                // "Исполняем" выбранную операцию, чтобы обновить готовности для след. шага.
                int idx = nextOp[chosen];
                Operation chosenOp = data.Jobs[chosen][idx];
                int start = Math.Max(jobReady[chosen], machineReady[chosenOp.Machine]);
                int end = start + chosenOp.Duration;
                nextOp[chosen]++;
                jobReady[chosen] = end;
                machineReady[chosenOp.Machine] = end;
                seq.Add(chosen);
            }
            return seq;
        }

        // ====================================================================
        //  МЕТОД 1.2 — Жадный алгоритм (ECT, Earliest Completion Time)
        //
        //  В отличие от простых правил, на каждом шаге РЕАЛЬНО вычисляем время
        //  завершения каждой готовой операции (с учётом переналадки) и выбираем ту,
        //  что закончится раньше всех. Так напрямую учитываем затраты на переналадку.
        // ====================================================================
        public static List<int> Greedy(JobShopData data, bool useSetup = true)
        {
            int n = data.NumJobs;
            int[] nextOp = new int[n];
            int[] jobReady = new int[n];
            int[] machineReady = new int[data.NumMachines];
            int[] machineLastFamily = new int[data.NumMachines];
            for (int m = 0; m < data.NumMachines; m++) machineLastFamily[m] = -1;

            var seq = new List<int>();
            int totalOps = data.TotalOperations();

            for (int step = 0; step < totalOps; step++)
            {
                int bestJob = -1;
                int bestEnd = int.MaxValue;   // самое большое возможное значение int
                int bestMachine = -1;

                // Перебираем все задания с оставшимися операциями.
                for (int j = 0; j < n; j++)
                {
                    if (nextOp[j] >= data.Jobs[j].Count) continue;  // у задания нет операций

                    Operation op = data.Jobs[j][nextOp[j]];
                    int machine = op.Machine;

                    int setup = 0;
                    if (useSetup && machineLastFamily[machine] != -1)
                        setup = data.SetupMatrix[machineLastFamily[machine], data.JobFamily[j]];

                    int start = Math.Max(jobReady[j], machineReady[machine] + setup);
                    int end = start + op.Duration;

                    // Жадный критерий: минимальное время завершения.
                    if (end < bestEnd)
                    {
                        bestEnd = end;
                        bestJob = j;
                        bestMachine = machine;
                    }
                }

                // Фиксируем выбранную операцию.
                nextOp[bestJob]++;
                jobReady[bestJob] = bestEnd;
                machineReady[bestMachine] = bestEnd;
                machineLastFamily[bestMachine] = data.JobFamily[bestJob];
                seq.Add(bestJob);
            }
            return seq;
        }
    }
}
