// ============================================================================
//  ScheduleDecoder.cs — ядро: превращает порядок операций в конкретное расписание
// ============================================================================
//
//  Все наши методы (правила приоритета, жадный, генетический) в итоге выдают
//  ПОСЛЕДОВАТЕЛЬНОСТЬ заданий (operation-based кодирование): список id заданий,
//  где задание i встречается ровно столько раз, сколько у него операций.
//  k-е появление задания i = "запустить k-ю операцию задания i".
//
//  Этот класс по такой последовательности строит расписание: для каждой операции
//  определяет момент старта и окончания, соблюдая:
//    1) технологический порядок внутри задания;
//    2) занятость машины (одна операция за раз) + время переналадки.
using System;
using System.Collections.Generic;
using System.Linq;

namespace FactoryScheduler
{
    public static class ScheduleDecoder
    {
        // --------------------------------------------------------------------
        //  Decode — основной метод.
        //
        //  Параметры:
        //    data       — все данные задачи;
        //    sequence   — operation-based последовательность заданий;
        //    useSetup   — учитывать ли время переналадки (true/false).
        //
        //  Возвращает кортеж: (makespan, список запланированных операций).
        //  'out' здесь не нужен — мы используем кортеж, это современнее и читабельнее.
        // --------------------------------------------------------------------
        public static (int makespan, List<ScheduledOp> scheduled) Decode(
            JobShopData data, IReadOnlyList<int> sequence, bool useSetup = true)
        {
            int n = data.NumJobs;

            // nextOp[j]   — индекс следующей невыполненной операции задания j.
            // jobReady[j] — момент, когда задание j освободится (конец его посл. операции).
            // machineReady[m]      — момент, когда машина m освободится.
            // machineLastFamily[m] — семейство последней детали на машине m (-1 = пусто).
            int[] nextOp = new int[n];
            int[] jobReady = new int[n];
            int[] machineReady = new int[data.NumMachines];
            int[] machineLastFamily = new int[data.NumMachines];
            for (int m = 0; m < data.NumMachines; m++)
                machineLastFamily[m] = -1;   // "машина ещё ничего не обрабатывала"

            var scheduled = new List<ScheduledOp>();

            // Идём по последовательности заданий слева направо.
            foreach (int job in sequence)
            {
                int opIdx = nextOp[job];                    // какая операция задания сейчас
                Operation op = data.Jobs[job][opIdx];       // сама операция
                int machine = op.Machine;
                int duration = op.Duration;

                // Считаем переналадку: если на машине меняется семейство — добавляем время.
                int setup = 0;
                if (useSetup && machineLastFamily[machine] != -1)
                {
                    int prevFamily = machineLastFamily[machine];
                    int curFamily = data.JobFamily[job];
                    setup = data.SetupMatrix[prevFamily, curFamily];
                }

                // Операция стартует, когда готовы И задание, И машина (с учётом переналадки).
                // Math.Max возвращает большее из двух чисел.
                int start = Math.Max(jobReady[job], machineReady[machine] + setup);
                int end = start + duration;

                scheduled.Add(new ScheduledOp(job, opIdx, machine, start, duration, setup));

                // Обновляем состояние после размещения операции.
                nextOp[job]++;
                jobReady[job] = end;
                machineReady[machine] = end;
                machineLastFamily[machine] = data.JobFamily[job];
            }

            // makespan — максимальное время окончания среди всех операций.
            int makespan = scheduled.Max(s => s.End);
            return (makespan, scheduled);
        }

        // --------------------------------------------------------------------
        //  Makespan — короткий помощник, когда нужно ТОЛЬКО число (без расписания).
        //  Используется как "функция приспособленности" в генетическом алгоритме.
        // --------------------------------------------------------------------
        public static int Makespan(JobShopData data, IReadOnlyList<int> sequence,
                                   bool useSetup = true)
        {
            return Decode(data, sequence, useSetup).makespan;
        }

        // --------------------------------------------------------------------
        //  BaseSequence — базовая последовательность: задание i повторено по числу
        //  его операций. Используется как заготовка для перемешивания.
        // --------------------------------------------------------------------
        public static List<int> BaseSequence(JobShopData data)
        {
            var seq = new List<int>();
            for (int j = 0; j < data.NumJobs; j++)
                for (int k = 0; k < data.Jobs[j].Count; k++)
                    seq.Add(j);
            return seq;
        }
    }
}
