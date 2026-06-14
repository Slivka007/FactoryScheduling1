// ============================================================================
//  DataLoader.cs — загрузка датасета JSSP и генерация данных о переналадках
// ============================================================================
//
//  'using' в начале файла подключает готовые библиотеки .NET, чтобы пользоваться
//  их классами по короткому имени (например, File вместо System.IO.File).
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;

namespace FactoryScheduler
{
    // 'static class' — класс, у которого нет состояния и который не создаётся как объект.
    // Мы вызываем его методы напрямую: DataLoader.Parse(...). Так удобно для утилит.
    public static class DataLoader
    {
        // --------------------------------------------------------------------
        //  Parse — читает файл бенчмарка Fisher-Thompson (формат OR-Library).
        //
        //  Формат:
        //     n_jobs n_machines
        //     m11 p11 m12 p12 ...   <- задание 0: пары (машина, длительность)
        //     ...
        //  Строки, начинающиеся с '#', — это комментарии, мы их пропускаем.
        // --------------------------------------------------------------------
        public static JobShopData Parse(string path)
        {
            // File.ReadAllLines читает весь файл и возвращает массив строк (string[]).
            string[] rawLines = File.ReadAllLines(path);

            // Отфильтровываем пустые строки и комментарии с помощью LINQ:
            //   .Select(l => l.Trim()) — убираем пробелы по краям каждой строки;
            //   .Where(...)            — оставляем только подходящие строки;
            //   .ToList()              — превращаем результат в List<string>.
            List<string> lines = rawLines
                .Select(l => l.Trim())
                .Where(l => l.Length > 0 && !l.StartsWith("#"))
                .ToList();

            // Первая значимая строка — это размеры задачи "n_jobs n_machines".
            // Split разбивает строку по пробелам; StringSplitOptions.RemoveEmptyEntries
            // отбрасывает лишние пустые элементы (если пробелов несколько подряд).
            int[] header = lines[0]
                .Split(' ', StringSplitOptions.RemoveEmptyEntries)
                .Select(int.Parse)   // каждую подстроку превращаем в число
                .ToArray();

            int numJobs = header[0];
            int numMachines = header[1];

            // Считываем сами задания.
            var jobs = new List<List<Operation>>();
            for (int j = 0; j < numJobs; j++)
            {
                // lines[1 + j] — строка j-го задания (строка 0 была заголовком).
                int[] nums = lines[1 + j]
                    .Split(' ', StringSplitOptions.RemoveEmptyEntries)
                    .Select(int.Parse)
                    .ToArray();

                var ops = new List<Operation>();
                // Числа идут парами: (machine, duration). Поэтому шаг цикла = 2.
                for (int k = 0; k < nums.Length; k += 2)
                {
                    int machine = nums[k];
                    int duration = nums[k + 1];
                    ops.Add(new Operation(machine, duration));
                }
                jobs.Add(ops);
            }

            // Генерируем дополнительные данные: семейства, матрицу переналадок, дедлайны.
            var (family, setup) = GenerateSetupData(numJobs, numMachines, seed: 42);
            int[] dueDates = GenerateDueDates(jobs, factor: 1.5);

            return new JobShopData(numJobs, numMachines, jobs, family, setup, dueDates);
        }

        // --------------------------------------------------------------------
        //  GenerateSetupData — синтетические семейства деталей и матрица переналадок.
        //
        //  Идея (из исходного файла): при смене "семейства" (цвета/оснастки) на одной
        //  машине возникает дополнительное время переналадки. Это демонстрирует, как
        //  алгоритмы учитывают минимизацию переналадок.
        //
        //  Возвращаемый тип '(int[], int[,])' — это КОРТЕЖ (tuple): функция возвращает
        //  СРАЗУ ДВА значения. Мы их позже "распаковываем": var (family, setup) = ...
        // --------------------------------------------------------------------
        public static (int[] family, int[,] setup) GenerateSetupData(
            int numJobs, int numMachines, int seed)
        {
            const int numFamilies = 3;
            // Random — генератор псевдослучайных чисел. С фиксированным seed результат
            // воспроизводим (одинаков при каждом запуске) — удобно для отладки.
            var rng = new Random(seed);

            // Семейство для каждого задания: случайное число 0..numFamilies-1.
            int[] family = new int[numJobs];
            for (int j = 0; j < numJobs; j++)
                family[j] = rng.Next(0, numFamilies);

            // Матрица переналадок numFamilies x numFamilies. Диагональ = 0 (нет смены).
            int[,] setup = new int[numFamilies, numFamilies];
            for (int a = 0; a < numFamilies; a++)
                for (int b = 0; b < numFamilies; b++)
                    setup[a, b] = (a == b) ? 0 : rng.Next(1, 4);  // 1..3 единиц времени

            return (family, setup);
        }

        // --------------------------------------------------------------------
        //  GenerateDueDates — дедлайны заданий для правила EDD.
        //  Дедлайн = суммарная длительность задания * коэффициент (длиннее задание —
        //  больше времени на него отводится).
        // --------------------------------------------------------------------
        public static int[] GenerateDueDates(List<List<Operation>> jobs, double factor)
        {
            int[] due = new int[jobs.Count];
            for (int j = 0; j < jobs.Count; j++)
            {
                int total = jobs[j].Sum(op => op.Duration);   // сумма длительностей
                due[j] = (int)(total * factor);
            }
            return due;
        }
    }
}
