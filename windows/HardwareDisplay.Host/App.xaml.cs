using System.Threading;
using System.Windows;
using HardwareDisplay.Host.Desktop;
using HardwareDisplay.Host.Runtime;

namespace HardwareDisplay.Host;

public partial class App : Application
{
    private const string InstanceMutexName = @"Local\HardwareDisplay.Host.Instance";
    private const string ShowWindowEventName = @"Local\HardwareDisplay.Host.ShowWindow";

    private Mutex? _instanceMutex;
    private EventWaitHandle? _showWindowSignal;
    private HostShell? _shell;

    /// <summary>Запуск с автозагрузки: окно не открывается, хост живёт в трее.</summary>
    public static bool StartInTray { get; private set; }

    protected override async void OnStartup(StartupEventArgs e)
    {
        // Повышенный запуск нужен только для правила брандмауэра: он выполняет netsh и выходит.
        if (e.Args.Contains(FirewallRule.AddArgument))
        {
            Shutdown(FirewallRule.ApplyElevated(add: true));
            return;
        }

        if (e.Args.Contains(FirewallRule.RemoveArgument))
        {
            Shutdown(FirewallRule.ApplyElevated(add: false));
            return;
        }

        StartInTray = e.Args.Contains("--tray");

        // Второй экземпляр не поднимает второй сервер: он просит первый показать окно.
        _instanceMutex = new Mutex(initiallyOwned: true, InstanceMutexName, out var isFirst);
        if (!isFirst)
        {
            _instanceMutex.Dispose();
            _instanceMutex = null;
            if (EventWaitHandle.TryOpenExisting(ShowWindowEventName, out var existing))
            {
                existing.Set();
                existing.Dispose();
            }

            Shutdown(0);
            return;
        }

        _showWindowSignal = new EventWaitHandle(false, EventResetMode.AutoReset, ShowWindowEventName);
        WatchShowRequests();

        base.OnStartup(e);

        _shell = new HostShell();
        await _shell.InitializeAsync().ConfigureAwait(true);

        // Окно открывается только на первом запуске или по явному запросу: без сопряжённых
        // телефонов пользователю нужен QR-код, в остальных случаях достаточно значка.
        var firstRun = _shell.Runtime.Pairing.Clients.Count == 0;
        if (firstRun || e.Args.Contains("--window"))
        {
            _shell.ShowSettings();
        }
    }

    protected override void OnExit(ExitEventArgs e)
    {
        _showWindowSignal?.Dispose();
        _instanceMutex?.ReleaseMutex();
        _instanceMutex?.Dispose();
        base.OnExit(e);
    }

    /// <summary>Фоновое ожидание запроса второго экземпляра: окно открывает первый процесс.</summary>
    private void WatchShowRequests()
    {
        var signal = _showWindowSignal!;
        var thread = new Thread(() =>
        {
            while (true)
            {
                try
                {
                    signal.WaitOne();
                }
                catch (Exception)
                {
                    return;
                }

                Dispatcher.Invoke(() => _shell?.ShowSettings());
            }
        })
        {
            IsBackground = true,
            Name = "HardwareDisplay window requests",
        };

        thread.Start();
    }
}
