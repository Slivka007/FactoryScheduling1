// ============================================================================
//  GeneticAlgorithm.cs — метагеуристика (метод 1.5): генетический алгоритм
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
using System;
using System.Collections.Generic;
using System.Linq;

namespace FactoryScheduler
{
    public class GeneticAlgorithm
    {
        private readonly JobShopData _data;   // данные задачи ('readonly' = задаётся 1 раз)
        private readonly Random _rng;         // генератор случайных чисел

        // Конструктор: получаем данные и seed для воспроизводимости.
        public GeneticAlgorithm(JobShopData data, int seed = 42)
        {
            _data = data;
            _rng = new Random(seed);
        }

        // --------------------------------------------------------------------
        //  Run — запуск алгоритма.
        //  popSize     — размер популяции;
        //  generations — число поколений;
        //  elite       — сколько лучших особей переходит без изменений;
        //  mutationRate— вероятность мутации потомка;
        //  seeds       — необязательные "затравочные" решения (от эвристик).
        //
        //  Возвращает (лучшая последовательность, её makespan, история по поколениям).
        // --------------------------------------------------------------------
        public (List<int> bestSeq, int bestMakespan, List<int> history) Run(
            int popSize = 60, int generations = 120, int elite = 4,
            double mutationRate = 0.2, List<List<int>>? seeds = null)
        {
            // ---- 1. Начальная популяция ----
            var population = new List<List<int>>();
            if (seeds != null)
                foreach (var s in seeds)
                    population.Add(new List<int>(s));   // копируем затравки

            while (population.Count < popSize)
                population.Add(RandomSequence());

            // Считаем приспособленность каждой особи.
            // Select((ind, i) => ...) даёт и элемент, и его индекс — здесь индекс не нужен.
            var fitness = population.Select(ind => Fitness(ind)).ToList();

            // Запоминаем лучшее решение за всё время.
            int bestIdx = IndexOfMin(fitness);
            var bestSeq = new List<int>(population[bestIdx]);
            int bestFit = fitness[bestIdx];
            var history = new List<int> { bestFit };

            // ---- Главный цикл по поколениям ----
            for (int gen = 0; gen < generations; gen++)
            {
                // Элитизм: сортируем индексы по приспособленности и берём лучших.
                var orderedIdx = Enumerable.Range(0, population.Count)
                    .OrderBy(i => fitness[i])
                    .ToList();

                var newPop = new List<List<int>>();
                for (int e = 0; e < elite; e++)
                    newPop.Add(new List<int>(population[orderedIdx[e]]));

                // Порождаем потомков, пока не заполним популяцию.
                while (newPop.Count < popSize)
                {
                    var p1 = TournamentSelect(population, fitness);
                    var p2 = TournamentSelect(population, fitness);
                    var child = JoxCrossover(p1, p2);
                    SwapMutation(child, mutationRate);
                    newPop.Add(child);
                }

                population = newPop;
                fitness = population.Select(ind => Fitness(ind)).ToList();

                int genBest = IndexOfMin(fitness);
                if (fitness[genBest] < bestFit)
                {
                    bestFit = fitness[genBest];
                    bestSeq = new List<int>(population[genBest]);
                }
                history.Add(bestFit);
            }

            return (bestSeq, bestFit, history);
        }

        // --------------------------------------------------------------------
        //  Fitness — приспособленность особи = makespan (минимизируем).
        // --------------------------------------------------------------------
        private int Fitness(List<int> sequence) => ScheduleDecoder.Makespan(_data, sequence);

        // --------------------------------------------------------------------
        //  RandomSequence — случайная допустимая последовательность.
        //  Берём базовую (job i повторён по числу операций) и перемешиваем (Фишер-Йетс).
        // --------------------------------------------------------------------
        private List<int> RandomSequence()
        {
            var seq = ScheduleDecoder.BaseSequence(_data);
            // Перемешивание Фишера-Йетса: идём с конца и меняем элемент со случайным.
            for (int i = seq.Count - 1; i > 0; i--)
            {
                int j = _rng.Next(0, i + 1);
                (seq[i], seq[j]) = (seq[j], seq[i]);   // обмен через кортеж — без temp-переменной
            }
            return seq;
        }

        // --------------------------------------------------------------------
        //  TournamentSelect — турнирный отбор: берём k случайных особей и
        //  возвращаем лучшую из них. Так лучшие чаще становятся родителями,
        //  но и слабые иногда проходят (это полезно для разнообразия).
        // --------------------------------------------------------------------
        private List<int> TournamentSelect(List<List<int>> pop, List<int> fits, int k = 3)
        {
            int bestIdx = -1;
            int bestVal = int.MaxValue;
            for (int t = 0; t < k; t++)
            {
                int idx = _rng.Next(0, pop.Count);
                if (fits[idx] < bestVal)
                {
                    bestVal = fits[idx];
                    bestIdx = idx;
                }
            }
            return pop[bestIdx];
        }

        // --------------------------------------------------------------------
        //  JoxCrossover — Job-based Order Crossover.
        //  Выбираем случайное подмножество заданий. Их гены берём из parent1 на их
        //  позициях; оставшиеся позиции заполняем генами parent2 в его порядке.
        //  Результат всегда корректен: число операций каждого задания сохраняется.
        // --------------------------------------------------------------------
        private List<int> JoxCrossover(List<int> parent1, List<int> parent2)
        {
            int n = _data.NumJobs;

            // Случайно выбираем примерно половину заданий в "наследуемое" множество.
            var chosenJobs = new HashSet<int>();   // HashSet — множество без повторов, быстрый поиск
            var allJobs = Enumerable.Range(0, n).OrderBy(_ => _rng.Next()).ToList();
            int take = Math.Max(1, n / 2);
            for (int i = 0; i < take; i++) chosenJobs.Add(allJobs[i]);

            // child[i] = null означает "позиция ещё не заполнена".
            // Используем int? (nullable int) — int, который может быть null.
            int?[] child = new int?[parent1.Count];
            for (int i = 0; i < parent1.Count; i++)
                if (chosenJobs.Contains(parent1[i]))
                    child[i] = parent1[i];          // фиксируем гены выбранных заданий из parent1

            // Оставшиеся позиции заполняем генами parent2 (только не выбранные задания).
            var fill = parent2.Where(g => !chosenJobs.Contains(g)).ToList();
            int fillPos = 0;
            for (int i = 0; i < child.Length; i++)
                if (child[i] == null)
                    child[i] = fill[fillPos++];

            // Преобразуем int?[] обратно в List<int> (значения гарантированно не null).
            return child.Select(x => x!.Value).ToList();
        }

        // --------------------------------------------------------------------
        //  SwapMutation — с вероятностью rate меняем местами два случайных гена.
        //  Изменяет список НА МЕСТЕ (по ссылке), поэтому ничего не возвращает.
        // --------------------------------------------------------------------
        private void SwapMutation(List<int> seq, double rate)
        {
            if (_rng.NextDouble() < rate)
            {
                int i = _rng.Next(0, seq.Count);
                int j = _rng.Next(0, seq.Count);
                (seq[i], seq[j]) = (seq[j], seq[i]);
            }
        }

        // --------------------------------------------------------------------
        //  IndexOfMin — индекс минимального элемента в списке (вспомогательный метод).
        // --------------------------------------------------------------------
        private static int IndexOfMin(List<int> values)
        {
            int bestIdx = 0;
            for (int i = 1; i < values.Count; i++)
                if (values[i] < values[bestIdx])
                    bestIdx = i;
            return bestIdx;
        }
    }
}
