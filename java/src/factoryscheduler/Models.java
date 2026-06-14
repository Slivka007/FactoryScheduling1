// ============================================================================
//  Models.java — модели данных для задачи планирования расписания завода (JSSP)
// ============================================================================
//
//  ВВЕДЕНИЕ ДЛЯ НОВИЧКА (отличия Java от C#)
//  -----------------------------------------
//  - В Java вместо 'namespace' используется 'package' (пакет). Имя пакета обычно
//    совпадает с путём к папке: здесь файлы лежат в src/factoryscheduler/,
//    поэтому пакет называется 'factoryscheduler'.
//  - КАЖДЫЙ public-класс или record должен лежать в ОТДЕЛЬНОМ файле с тем же именем.
//    Поэтому здесь все три типа объявлены БЕЗ модификатора public, кроме одного —
//    тогда их можно держать в одном файле Models.java (они видны внутри пакета).
//  - В Java нет "свойств" { get; init; } как в C#. Вместо них:
//      * для неизменяемых данных используют 'record' (как в C# 9+, но компоненты
//        задаются в скобках, а доступ — через методы machine(), duration() и т.д.);
//      * для обычных классов пишут поля + методы-геттеры.
package factoryscheduler;

import java.util.List;

// ----------------------------------------------------------------------------
//  Operation — одна операция задания (на какой машине и сколько длится).
//
//  'record' в Java автоматически создаёт:
//    - конструктор Operation(int machine, int duration);
//    - методы доступа machine() и duration() (без слова get!);
//    - equals/hashCode/toString.
//  Компоненты record неизменяемы (final) — это аналог { get; init; } из C#.
// ----------------------------------------------------------------------------
record Operation(int machine, int duration) { }

// ----------------------------------------------------------------------------
//  ScheduledOp — операция, уже размещённая в расписании (со временем старта).
//  Используется для печати финального расписания (текстовая "диаграмма Ганта").
// ----------------------------------------------------------------------------
record ScheduledOp(int job, int opIndex, int machine, int start, int duration, int setup) {
    // В record можно добавлять собственные методы.
    // end() — вычисляемое значение: момент окончания операции.
    int end() {
        return start + duration;
    }
}

// ----------------------------------------------------------------------------
//  JobShopData — все входные данные задачи в одном месте.
//
//  Типы коллекций в Java:
//    List<Operation>        — список операций одного задания (аналог C# List).
//    List<List<Operation>>  — список заданий; каждое задание — список операций.
//    int[]                  — массив целых (семейство каждого задания, дедлайны).
//    int[][]                — "массив массивов" = двумерная матрица переналадок.
//                             (в Java нет int[,] как в C#, используется int[][]).
//
//  Это обычный класс с полями 'final' (задаются один раз в конструкторе) и
//  методами-геттерами для доступа к ним.
// ----------------------------------------------------------------------------
class JobShopData {
    private final int numJobs;                  // число заданий
    private final int numMachines;              // число машин
    private final List<List<Operation>> jobs;   // задания с операциями
    private final int[] jobFamily;              // семейство (цвет/тип) каждого задания
    private final int[][] setupMatrix;          // матрица времени переналадок
    private final int[] dueDates;               // дедлайны заданий (для правила EDD)

    JobShopData(int numJobs, int numMachines, List<List<Operation>> jobs,
                int[] jobFamily, int[][] setupMatrix, int[] dueDates) {
        this.numJobs = numJobs;
        this.numMachines = numMachines;
        this.jobs = jobs;
        this.jobFamily = jobFamily;
        this.setupMatrix = setupMatrix;
        this.dueDates = dueDates;
    }

    // Методы-геттеры. В Java это стандартный способ дать доступ к полям
    // (аналог свойств C#). Имена принято начинать с get..., но для краткости
    // и читабельности здесь мы оставили короткие имена.
    int numJobs()                  { return numJobs; }
    int numMachines()              { return numMachines; }
    List<List<Operation>> jobs()   { return jobs; }
    int[] jobFamily()              { return jobFamily; }
    int[][] setupMatrix()          { return setupMatrix; }
    int[] dueDates()               { return dueDates; }

    // Сколько всего операций во всех заданиях.
    // Stream API (аналог LINQ из C#):
    //   jobs.stream()              — превращаем список в "поток";
    //   .mapToInt(List::size)      — для каждого задания берём его размер (число операций);
    //   .sum()                     — суммируем.
    int totalOperations() {
        return jobs.stream().mapToInt(List::size).sum();
    }
}
