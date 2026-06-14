// ============================================================================
//  ScheduleDecoder.java — ядро: превращает порядок операций в конкретное расписание
// ============================================================================
//
//  Все методы (правила приоритета, жадный, генетический) в итоге выдают
//  ПОСЛЕДОВАТЕЛЬНОСТЬ заданий (operation-based кодирование): список id заданий,
//  где задание i встречается ровно столько раз, сколько у него операций.
//  k-е появление задания i = "запустить k-ю операцию задания i".
package factoryscheduler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class ScheduleDecoder {

    private ScheduleDecoder() { }

    // ------------------------------------------------------------------------
    //  Небольшой контейнер для результата декодирования.
    //  В Java нет кортежей (tuple) как в C# (int, List), поэтому для возврата
    //  ДВУХ значений сразу мы используем маленький record.
    // ------------------------------------------------------------------------
    record DecodeResult(int makespan, List<ScheduledOp> scheduled) { }

    // ------------------------------------------------------------------------
    //  decode — основной метод. По последовательности заданий строит расписание.
    //
    //    data       — все данные задачи;
    //    sequence   — operation-based последовательность заданий;
    //    useSetup   — учитывать ли время переналадки.
    // ------------------------------------------------------------------------
    static DecodeResult decode(JobShopData data, List<Integer> sequence, boolean useSetup) {
        int n = data.numJobs();

        // nextOp[j]   — индекс следующей невыполненной операции задания j.
        // jobReady[j] — момент, когда задание j освободится.
        // machineReady[m]      — момент, когда машина m освободится.
        // machineLastFamily[m] — семейство последней детали на машине m (-1 = пусто).
        int[] nextOp = new int[n];
        int[] jobReady = new int[n];
        int[] machineReady = new int[data.numMachines()];
        int[] machineLastFamily = new int[data.numMachines()];
        // Arrays.fill быстро заполняет массив значением -1 ("машина ещё пустая").
        Arrays.fill(machineLastFamily, -1);

        List<ScheduledOp> scheduled = new ArrayList<>();

        // Идём по последовательности заданий слева направо.
        for (int job : sequence) {
            int opIdx = nextOp[job];                          // какая операция сейчас
            Operation op = data.jobs().get(job).get(opIdx);   // сама операция
            int machine = op.machine();
            int duration = op.duration();

            // Переналадка: если на машине меняется семейство — добавляем время.
            int setup = 0;
            if (useSetup && machineLastFamily[machine] != -1) {
                int prevFamily = machineLastFamily[machine];
                int curFamily = data.jobFamily()[job];
                setup = data.setupMatrix()[prevFamily][curFamily];
            }

            // Операция стартует, когда готовы И задание, И машина (с учётом переналадки).
            int start = Math.max(jobReady[job], machineReady[machine] + setup);
            int end = start + duration;

            scheduled.add(new ScheduledOp(job, opIdx, machine, start, duration, setup));

            // Обновляем состояние после размещения операции.
            nextOp[job]++;
            jobReady[job] = end;
            machineReady[machine] = end;
            machineLastFamily[machine] = data.jobFamily()[job];
        }

        // makespan — максимальное время окончания среди всех операций.
        int makespan = 0;
        for (ScheduledOp s : scheduled) {
            makespan = Math.max(makespan, s.end());
        }
        return new DecodeResult(makespan, scheduled);
    }

    // ------------------------------------------------------------------------
    //  makespan — короткий помощник, когда нужно ТОЛЬКО число (без расписания).
    //  Используется как "функция приспособленности" в генетическом алгоритме.
    // ------------------------------------------------------------------------
    static int makespan(JobShopData data, List<Integer> sequence) {
        return decode(data, sequence, true).makespan();
    }

    // ------------------------------------------------------------------------
    //  baseSequence — базовая последовательность: задание i повторено по числу
    //  его операций. Заготовка для перемешивания.
    // ------------------------------------------------------------------------
    static List<Integer> baseSequence(JobShopData data) {
        List<Integer> seq = new ArrayList<>();
        for (int j = 0; j < data.numJobs(); j++) {
            int ops = data.jobs().get(j).size();
            for (int k = 0; k < ops; k++) {
                seq.add(j);
            }
        }
        return seq;
    }
}
