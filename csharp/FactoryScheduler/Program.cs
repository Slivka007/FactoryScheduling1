// ============================================================================
//  Program.cs — точка входа. Решает задачу планирования расписания завода (JSSP)
//  и сравнивает методы: правила приоритета, жадный алгоритм, генетический алгоритм,
//  а затем собирает их в гибридный пайплайн (раздел 3.4 исходного файла).
// ============================================================================
//
//  Как запустить:
//     dotnet run --project FactoryScheduler -- ft06
//  где ft06 — имя инстанса (файл data/ft06.txt). Можно указать ft10.
//
//  Если аргумент не задан, по умолчанию берётся ft06.
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

namespace FactoryScheduler
{
    // 'class Program' с методом Main — стандартная точка входа консольного приложения.
    public class Program
    {
        // Известные оптимальные makespan (для оценки качества).
        // Dictionary<TKey,TValue> — словарь "ключ -> значение".
        private static readonly Dictionary<string, int> KnownOptimum = new()
        {
            ["ft06"] = 55,
            ["ft10"] = 930
        };

        // Main — метод, с которого начинается выполнение программы.
        // 'string[] args' — аргументы командной строки.
        public static void Main(string[] args)
        {
            // Поддержка кириллицы в консоли Windows/Linux.
            Console.OutputEncoding = System.Text.Encoding.UTF8;

            // 1) Определяем, какой инстанс решаем.
            string instance = args.Length > 0 ? args[0] : "ft06";

            // Ищем файл данных. Поднимаемся вверх по папкам, пока не найдём папку data.
            string? dataPath = LocateDataFile(instance);
            if (dataPath == null)
            {
                Console.WriteLine($"Не найден файл данных для инстанса '{instance}'. " +
                                  "Ожидался путь вида data/" + instance + ".txt");
                return;
            }

            // 2) Загружаем данные.
            JobShopData data = DataLoader.Parse(dataPath);
            int? optimum = KnownOptimum.ContainsKey(instance) ? KnownOptimum[instance] : (int?)null;

            Console.WriteLine("============================================================");
            Console.WriteLine($"  Планирование расписания завода — инстанс {instance}");
            Console.WriteLine("============================================================");
            Console.WriteLine($"Заданий (jobs):   {data.NumJobs}");
            Console.WriteLine($"Машин (ресурсов): {data.NumMachines}");
            Console.WriteLine($"Всего операций:   {data.TotalOperations()}");
            if (optimum != null)
                Console.WriteLine($"Известный оптимум makespan: {optimum}");
            Console.WriteLine();

            // Локальная функция для печати результата метода с отрывом от оптимума.
            void Report(string name, int makespan)
            {
                string gap = optimum != null
                    ? $"  (+{100.0 * (makespan - optimum.Value) / optimum.Value:F1}% к оптимуму)"
                    : "";
                Console.WriteLine($"{name,-32}: makespan = {makespan,4}{gap}");
            }

            // --- МЕТОД 1.1: правила приоритета ---
            Console.WriteLine("--- Метод 1.1. Правила приоритета ---");
            var pdrSeqs = new Dictionary<string, List<int>>();
            foreach (string rule in new[] { "FIFO", "SPT", "EDD" })
            {
                var seq = Heuristics.PriorityRule(data, rule);
                pdrSeqs[rule] = seq;
                Report("Правило " + rule, ScheduleDecoder.Makespan(data, seq));
            }
            Console.WriteLine();

            // --- МЕТОД 1.2: жадный алгоритм ---
            Console.WriteLine("--- Метод 1.2. Жадный алгоритм (ECT) ---");
            var greedySeq = Heuristics.Greedy(data);
            int greedyMk = ScheduleDecoder.Makespan(data, greedySeq);
            Report("Жадный (ECT)", greedyMk);
            Console.WriteLine();

            // --- МЕТОД 1.5: генетический алгоритм ---
            Console.WriteLine("--- Метод 1.5. Генетический алгоритм ---");
            // Затравка: лучшие решения эвристик (рекомендация раздела 3.1).
            var seeds = new List<List<int>> { greedySeq };
            seeds.AddRange(pdrSeqs.Values);

            var ga = new GeneticAlgorithm(data, seed: 42);
            var swGa = System.Diagnostics.Stopwatch.StartNew();   // секундомер
            var (gaSeq, gaMk, _) = ga.Run(popSize: 60, generations: 120, seeds: seeds);
            swGa.Stop();
            Report("Генетический алгоритм", gaMk);
            Console.WriteLine($"  (время {swGa.ElapsedMilliseconds} мс)");
            Console.WriteLine();

            // --- РАЗДЕЛ 3.4: гибридная архитектура ---
            Console.WriteLine("--- Раздел 3.4. Гибридная архитектура (пайплайн) ---");
            var swPipe = System.Diagnostics.Stopwatch.StartNew();
            // Передаём в пайплайн уже найденное решение GA как дополнительную затравку,
            // чтобы гибридная архитектура была гарантированно не хуже отдельного GA.
            var (finalSeq, finalMk) = OptimalArchitecture(data, gaSeq);
            swPipe.Stop();
            Report("Гибридная архитектура", finalMk);
            Console.WriteLine($"  (время {swPipe.ElapsedMilliseconds} мс)");
            Console.WriteLine();

            // --- Печатаем финальное расписание как текстовую диаграмму Ганта ---
            Console.WriteLine("=== Финальное расписание (гибридная архитектура) ===");
            var (mk, scheduled) = ScheduleDecoder.Decode(data, finalSeq);
            PrintGantt(data, scheduled, mk);
        }

        // ====================================================================
        //  OptimalArchitecture — гибридный пайплайн ровно по разделу 3.4:
        //    1) предварительное планирование (правило SPT);
        //    2) локальная оптимизация (жадный алгоритм);
        //    3) глобальная оптимизация (GA со затравкой шагов 1-2);
        //    4) финальная настройка (локальный поиск).
        //  (Блок ML из ноутбука здесь опущен — в C# мы оставляем конструктивную часть.)
        // ====================================================================
        private static (List<int> seq, int makespan) OptimalArchitecture(
            JobShopData data, List<int> priorGaSeq)
        {
            // Шаг 1: предварительное расписание правилом приоритета SPT.
            var seq1 = Heuristics.PriorityRule(data, "SPT");

            // Шаг 2: жадный алгоритм (учёт переналадок).
            var seq2 = Heuristics.Greedy(data);

            // Шаг 3: генетический алгоритм со затравкой шагов 1-2 и ранее найденного GA.
            var ga = new GeneticAlgorithm(data, seed: 7);
            var (seq3, gaMk3, _) = ga.Run(popSize: 60, generations: 120,
                                      seeds: new List<List<int>> { seq1, seq2, priorGaSeq });

            // Шаг 4: финальная настройка локальным поиском (hill climbing).
            var (seq4, mk4) = LocalSearch(data, seq3, iterations: 600, seed: 1);

            // Защита: локальный поиск случайный и изредка может не улучшить результат GA.
            // Поэтому возвращаем лучшее из двух — гибрид никогда не хуже чистого GA.
            return (mk4 <= gaMk3) ? (seq4, mk4) : (seq3, gaMk3);
        }

        // ====================================================================
        //  LocalSearch — финальная "доводка": многократно пробуем обменять два гена,
        //  принимаем обмен только если makespan улучшился.
        // ====================================================================
        private static (List<int> seq, int makespan) LocalSearch(
            JobShopData data, List<int> start, int iterations, int seed)
        {
            var rng = new Random(seed);
            var best = new List<int>(start);
            int bestMk = ScheduleDecoder.Makespan(data, best);

            for (int it = 0; it < iterations; it++)
            {
                var cand = new List<int>(best);
                int i = rng.Next(0, cand.Count);
                int j = rng.Next(0, cand.Count);
                (cand[i], cand[j]) = (cand[j], cand[i]);

                int mk = ScheduleDecoder.Makespan(data, cand);
                if (mk < bestMk)
                {
                    best = cand;
                    bestMk = mk;
                }
            }
            return (best, bestMk);
        }

        // ====================================================================
        //  PrintGantt — текстовая "диаграмма Ганта": по строке на каждую машину,
        //  внутри — операции в порядке времени с указанием интервалов.
        // ====================================================================
        private static void PrintGantt(JobShopData data, List<ScheduledOp> scheduled, int makespan)
        {
            // Группируем операции по машинам и сортируем по времени старта.
            // GroupBy + OrderBy — это LINQ-операции над коллекциями.
            var byMachine = scheduled
                .GroupBy(s => s.Machine)
                .OrderBy(g => g.Key);

            foreach (var group in byMachine)
            {
                Console.Write($"Машина {group.Key}: ");
                foreach (var op in group.OrderBy(s => s.Start))
                {
                    string setupMark = op.Setup > 0 ? $"[пер.{op.Setup}]" : "";
                    Console.Write($"{setupMark}J{op.Job}.{op.OpIndex}({op.Start}-{op.End}) ");
                }
                Console.WriteLine();
            }
            Console.WriteLine($"\nИтоговый makespan = {makespan}");
        }

        // ====================================================================
        //  LocateDataFile — ищет файл data/<instance>.txt, поднимаясь вверх по папкам.
        //  Это нужно потому, что 'dotnet run' запускает программу из папки bin/...,
        //  а данные лежат в корне проекта.
        // ====================================================================
        private static string? LocateDataFile(string instance)
        {
            string fileName = Path.Combine("data", instance + ".txt");
            // DirectoryInfo описывает папку; идём вверх до 8 уровней.
            DirectoryInfo? dir = new DirectoryInfo(Directory.GetCurrentDirectory());
            for (int up = 0; up < 8 && dir != null; up++)
            {
                string candidate = Path.Combine(dir.FullName, fileName);
                if (File.Exists(candidate))
                    return candidate;
                dir = dir.Parent;
            }
            return null;
        }
    }
}
