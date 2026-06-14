// ============================================================================
//  GeneticAlgorithm.java — метагеуристика (метод 1.5): генетический алгоритм
// ============================================================================
//
//  ИДЕЯ. Имитируем эволюцию. Каждое расписание — "особь" (хромосома), её "ген" —
//  operation-based последовательность заданий. Алгоритм:
//    1) начальная популяция (случайные + хорошие "затравки" от эвристик);
//    2) приспособленность (fitness) = makespan (чем меньше, тем лучше);
//    3) отбор лучших (турнирная селекция);
//    4) скрещивание (кроссовер JOX, сохраняющий корректность кодирования);
//    5) мутация (случайный обмен двух генов);
//    6) повторяем заданное число поколений.
package factoryscheduler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

class GeneticAlgorithm {

    private final JobShopData data;   // данные задачи ('final' = задаётся один раз)
    private final Random rng;         // генератор случайных чисел

    // Конструктор: получаем данные и seed для воспроизводимости.
    GeneticAlgorithm(JobShopData data, int seed) {
        this.data = data;
        this.rng = new Random(seed);
    }

    // ------------------------------------------------------------------------
    //  Контейнер результата: лучшая последовательность, её makespan и история.
    //  (в Java нет кортежей, поэтому возвращаем небольшой record).
    // ------------------------------------------------------------------------
    record Result(List<Integer> bestSeq, int bestMakespan, List<Integer> history) { }

    // ------------------------------------------------------------------------
    //  run — запуск алгоритма.
    //    popSize      — размер популяции;
    //    generations  — число поколений;
    //    elite        — сколько лучших особей переходит без изменений;
    //    mutationRate — вероятность мутации потомка;
    //    seeds        — необязательные "затравочные" решения (может быть null).
    // ------------------------------------------------------------------------
    Result run(int popSize, int generations, int elite, double mutationRate,
               List<List<Integer>> seeds) {

        // ---- 1. Начальная популяция ----
        List<List<Integer>> population = new ArrayList<>();
        if (seeds != null) {
            for (List<Integer> s : seeds) {
                population.add(new ArrayList<>(s));   // копируем затравки
            }
        }
        while (population.size() < popSize) {
            population.add(randomSequence());
        }

        // Приспособленность каждой особи.
        List<Integer> fitness = new ArrayList<>();
        for (List<Integer> ind : population) {
            fitness.add(fitness(ind));
        }

        // Лучшее решение за всё время.
        int bestIdx = indexOfMin(fitness);
        List<Integer> bestSeq = new ArrayList<>(population.get(bestIdx));
        int bestFit = fitness.get(bestIdx);
        List<Integer> history = new ArrayList<>();
        history.add(bestFit);

        // ---- Главный цикл по поколениям ----
        for (int gen = 0; gen < generations; gen++) {

            // Элитизм: индексы, отсортированные по приспособленности (по возрастанию).
            // ВАЖНО: лямбда в Java может ссылаться только на final или "эффективно final"
            // переменные. Переменная fitness переназначается в цикле, поэтому для лямбды
            // делаем локальную неизменяемую копию ссылки.
            final List<Integer> fitnessRef = fitness;
            List<Integer> orderedIdx = new ArrayList<>();
            for (int i = 0; i < population.size(); i++) orderedIdx.add(i);
            // sort с компаратором: сравниваем особи по их fitness.
            orderedIdx.sort((a, b) -> Integer.compare(fitnessRef.get(a), fitnessRef.get(b)));

            List<List<Integer>> newPop = new ArrayList<>();
            for (int e = 0; e < elite; e++) {
                newPop.add(new ArrayList<>(population.get(orderedIdx.get(e))));
            }

            // Порождаем потомков, пока не заполним популяцию.
            while (newPop.size() < popSize) {
                List<Integer> p1 = tournamentSelect(population, fitness, 3);
                List<Integer> p2 = tournamentSelect(population, fitness, 3);
                List<Integer> child = joxCrossover(p1, p2);
                swapMutation(child, mutationRate);
                newPop.add(child);
            }

            population = newPop;
            fitness = new ArrayList<>();
            for (List<Integer> ind : population) {
                fitness.add(fitness(ind));
            }

            int genBest = indexOfMin(fitness);
            if (fitness.get(genBest) < bestFit) {
                bestFit = fitness.get(genBest);
                bestSeq = new ArrayList<>(population.get(genBest));
            }
            history.add(bestFit);
        }

        return new Result(bestSeq, bestFit, history);
    }

    // Приспособленность = makespan (минимизируем).
    private int fitness(List<Integer> sequence) {
        return ScheduleDecoder.makespan(data, sequence);
    }

    // ------------------------------------------------------------------------
    //  randomSequence — случайная допустимая последовательность.
    //  Берём базовую и перемешиваем (Фишер-Йетс).
    // ------------------------------------------------------------------------
    private List<Integer> randomSequence() {
        List<Integer> seq = ScheduleDecoder.baseSequence(data);
        for (int i = seq.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            // обмен элементов: в Java нет кортежного обмена, делаем через временную переменную
            int tmp = seq.get(i);
            seq.set(i, seq.get(j));
            seq.set(j, tmp);
        }
        return seq;
    }

    // ------------------------------------------------------------------------
    //  tournamentSelect — турнирный отбор: берём k случайных особей и возвращаем
    //  лучшую из них.
    // ------------------------------------------------------------------------
    private List<Integer> tournamentSelect(List<List<Integer>> pop, List<Integer> fits, int k) {
        int bestIdx = -1;
        int bestVal = Integer.MAX_VALUE;
        for (int t = 0; t < k; t++) {
            int idx = rng.nextInt(pop.size());
            if (fits.get(idx) < bestVal) {
                bestVal = fits.get(idx);
                bestIdx = idx;
            }
        }
        return pop.get(bestIdx);
    }

    // ------------------------------------------------------------------------
    //  joxCrossover — Job-based Order Crossover.
    //  Выбираем случайное подмножество заданий. Их гены берём из parent1 на их
    //  позициях; оставшиеся позиции заполняем генами parent2 в его порядке.
    //  Результат всегда корректен (число операций каждого задания сохраняется).
    // ------------------------------------------------------------------------
    private List<Integer> joxCrossover(List<Integer> parent1, List<Integer> parent2) {
        int n = data.numJobs();

        // Случайно выбираем примерно половину заданий.
        List<Integer> allJobs = new ArrayList<>();
        for (int i = 0; i < n; i++) allJobs.add(i);
        java.util.Collections.shuffle(allJobs, rng);  // перемешиваем тем же rng
        int take = Math.max(1, n / 2);
        Set<Integer> chosenJobs = new HashSet<>(allJobs.subList(0, take));

        // child заполняем значением null = "позиция ещё пуста".
        // Integer (а не int) может быть null — это удобно для отметки пустых ячеек.
        Integer[] child = new Integer[parent1.size()];
        for (int i = 0; i < parent1.size(); i++) {
            if (chosenJobs.contains(parent1.get(i))) {
                child[i] = parent1.get(i);   // фиксируем гены выбранных заданий из parent1
            }
        }

        // Оставшиеся позиции заполняем генами parent2 (не выбранные задания).
        List<Integer> fill = new ArrayList<>();
        for (int g : parent2) {
            if (!chosenJobs.contains(g)) {
                fill.add(g);
            }
        }
        int fillPos = 0;
        List<Integer> result = new ArrayList<>();
        for (Integer value : child) {
            if (value == null) {
                result.add(fill.get(fillPos++));
            } else {
                result.add(value);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------------
    //  swapMutation — с вероятностью rate меняем местами два случайных гена.
    //  Изменяет список НА МЕСТЕ.
    // ------------------------------------------------------------------------
    private void swapMutation(List<Integer> seq, double rate) {
        if (rng.nextDouble() < rate) {
            int i = rng.nextInt(seq.size());
            int j = rng.nextInt(seq.size());
            int tmp = seq.get(i);
            seq.set(i, seq.get(j));
            seq.set(j, tmp);
        }
    }

    // Индекс минимального элемента в списке.
    private static int indexOfMin(List<Integer> values) {
        int bestIdx = 0;
        for (int i = 1; i < values.size(); i++) {
            if (values.get(i) < values.get(bestIdx)) {
                bestIdx = i;
            }
        }
        return bestIdx;
    }
}
