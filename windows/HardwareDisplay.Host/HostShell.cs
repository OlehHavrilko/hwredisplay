using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Threading;
using HardwareDisplay.Host.Desktop;
using HardwareDisplay.Host.Runtime;

namespace HardwareDisplay.Host;

/// <summary>
/// Оболочка хоста: живёт без окна. Держит сервер, датчики и значок в трее, а окно
/// создаёт только по требованию и освобождает при закрытии. Сбор датчиков включается
/// только при открытом окне или подключённом телефоне: в трее в простое процесс
/// не опрашивает оборудование и не тратит процессор.
/// </summary>
public sealed class HostShell
{
    private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromSeconds(1) };
    private readonly TrayIcon _tray;
    private MainWindow? _window;
    private bool _trayHintShown;

    public HostShell()
    {
        Runtime = AppRuntime.Create();
        Runtime.Server.SessionsChanged += UpdateDemand;
        _tray = new TrayIcon(this);
        _timer.Tick += OnTick;
        _timer.Start();
    }

    public AppRuntime Runtime { get; }

    public bool HasWindow => _window is not null;

    public async Task InitializeAsync()
    {
        await Runtime.StartAsync().ConfigureAwait(true);
        UpdateDemand();
        _tray.RefreshState();

        // Через полминуты после старта LHM и JIT уже отработали: если окна нет,
        // возвращаем системе страницы, которые больше не нужны.
        var settle = new DispatcherTimer { Interval = TimeSpan.FromSeconds(30) };
        settle.Tick += (_, _) =>
        {
            settle.Stop();
            if (!HasWindow)
            {
                TrimWorkingSet();
            }
        };
        settle.Start();
    }

    public void ShowSettings()
    {
        if (_window is null)
        {
            _window = new MainWindow(Runtime);
            _window.Closed += (_, _) =>
            {
                _window = null;
                UpdateDemand();
                _tray.RefreshState();
                TrimWorkingSet();

                if (!_trayHintShown)
                {
                    _trayHintShown = true;
                    _tray.Notify(
                        "HardwareDisplay работает в трее",
                        "Сервер и датчики продолжают работать. Окно открывается двойным щелчком по значку.");
                }
            };
        }

        _window.Show();
        _window.WindowState = WindowState.Normal;
        _window.Activate();
        _window.RefreshAll();
        UpdateDemand();
        _tray.RefreshState();
    }

    public async Task ToggleServerAsync()
    {
        if (Runtime.Server.IsRunning)
        {
            await Runtime.StopAsync().ConfigureAwait(true);
        }
        else
        {
            await Runtime.StartAsync().ConfigureAwait(true);
        }

        UpdateDemand();
        _tray.RefreshState();
        _window?.RefreshAll();
    }

    public async Task ExitAsync()
    {
        _timer.Stop();
        _tray.Dispose();

        await Runtime.StopAsync().ConfigureAwait(true);
        await Runtime.DisposeAsync().ConfigureAwait(true);

        _window?.Close();
        Application.Current.Shutdown();
    }

    private void OnTick(object? sender, EventArgs e)
    {
        _tray.RefreshState();
        _window?.OnHostTick();
    }

    /// <summary>Сбор нужен, только когда данные кто-то потребляет.</summary>
    private void UpdateDemand()
    {
        var demand = Runtime.Server.IsRunning && (HasWindow || Runtime.Server.ActiveSessions > 0);
        var wasDemand = Runtime.Collector.Demand;
        Runtime.Collector.SetDemand(demand);

        // Телефон ушёл в фон: опрос остановлен, рабочий набор можно вернуть системе.
        if (wasDemand && !demand && !HasWindow)
        {
            TrimWorkingSet();
        }
    }

    /// <summary>
    /// После закрытия окна WPF-разметка остаётся в куче процесса. Хосту в трее полтораста
    /// мегабайт незачем, поэтому просим Windows выгрузить рабочий набор: при следующем
    /// открытии окна страницы поднимутся обратно с диска.
    /// </summary>
    private static void TrimWorkingSet()
    {
        try
        {
            using var process = Process.GetCurrentProcess();
            SetProcessWorkingSetSize(process.Handle, -1, -1);
        }
        catch (Exception)
        {
            // Урезание памяти — оптимизация, а не условие работы.
        }
    }

    [DllImport("kernel32.dll")]
    private static extern bool SetProcessWorkingSetSize(IntPtr process, nint minimum, nint maximum);
}
