using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Runtime.CompilerServices;
using System.Windows;
using System.Windows.Data;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using HardwareDisplay.Core.Collection;
using HardwareDisplay.Core.Model;
using HardwareDisplay.Host.Desktop;
using HardwareDisplay.Host.Pairing;
using HardwareDisplay.Host.Runtime;
using QRCoder;

namespace HardwareDisplay.Host;

public partial class MainWindow : Window
{
    private static readonly Brush ValueOk = Frozen("#D4F86E");
    private static readonly Brush ValueWaiting = Frozen("#FFCF79");
    private static readonly Brush ValueOffline = Frozen("#6B7784");
    private static readonly Brush DetailOk = Frozen("#9AA6B2");
    private static readonly Brush DetailWarn = Frozen("#FFCF79");

    private readonly AppRuntime _runtime;
    private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromSeconds(1) };
    private readonly ObservableCollection<SensorRow> _sensors = [];
    private readonly ObservableCollection<ClientRow> _clients = [];
    private readonly Dictionary<string, SensorRow> _rowsBySensor = new(StringComparer.Ordinal);
    private readonly ListCollectionView _sensorView;
    private readonly Process _self = Process.GetCurrentProcess();

    private Catalog? _displayedCatalog;
    private TelemetryFrame? _displayedFrame;
    private Dictionary<(string, string), string> _byDeviceAndMetric = [];
    private Dictionary<string, string> _deviceLabels = new(StringComparer.Ordinal);
    private string? _renderedInviteCode;
    private TimeSpan _lastCpuTime;
    private DateTime _lastStatsAt = DateTime.UtcNow;

    public MainWindow(AppRuntime runtime)
    {
        InitializeComponent();

        _runtime = runtime;

        _sensorView = new ListCollectionView(_sensors)
        {
            GroupDescriptions = { new PropertyGroupDescription(nameof(SensorRow.Group)) },
        };

        SensorList.ItemsSource = _sensorView;
        ClientList.ItemsSource = _clients;

        DataPathText.Text = _runtime.DataDirectory;
        HostNameText.Text = _runtime.HostName;
        FingerprintText.Text = _runtime.Identity.FingerprintSha256;

        Loaded += OnLoadedAsync;
        Closed += (_, _) => _timer.Stop();
        IsVisibleChanged += (_, _) =>
        {
            if (IsVisible)
            {
                _timer.Start();
                OnHostTick();
            }
            else
            {
                _timer.Stop();
            }
        };

        _timer.Tick += (_, _) => OnHostTick();
        _lastCpuTime = _self.TotalProcessorTime;
    }

    public AppRuntime Runtime => _runtime;

    private async void OnLoadedAsync(object sender, RoutedEventArgs e)
    {
        if (!_runtime.Server.IsRunning)
        {
            await StartServerAsync().ConfigureAwait(true);
        }

        _timer.Start();
        RefreshAll();
    }

    /// <summary>Обновление окна раз в секунду, пока оно видно. Скрытое окно таймер не держит.</summary>
    public void OnHostTick()
    {
        UpdateServerState();
        UpdateInvite();
        UpdateSensors();
        UpdateClients();
        UpdateSelfStats();
    }

    /// <summary>Обновление всех блоков окна: вызывается при открытии и после действий в трее.</summary>
    public void RefreshAll()
    {
        UpdateServerState();
        UpdateInvite();
        UpdateSensors();
        UpdateClients();
        UpdateSelfStats();
    }

    private async Task StartServerAsync()
    {
        var started = await _runtime.StartAsync().ConfigureAwait(true);

        if (!started)
        {
            DiagnosticText.Text = _runtime.Diagnostic;
            ToggleServerButton.Content = "Запустить сервер";
            UpdateServerState();
            return;
        }

        DiagnosticText.Text = string.Empty;
        ToggleServerButton.Content = "Остановить сервер";
        UpdateServerState();
        RenderInvite();
    }

    private void UpdateServerState()
    {
        var running = _runtime.Server.IsRunning;

        ServerDot.Fill = (Brush)FindResource(running ? "Ok" : "Warn");
        ServerStateText.Text = running ? "Сервер работает" : "Сервер остановлен";
        ToggleServerButton.Content = running ? "Остановить сервер" : "Запустить сервер";

        AddressText.Text = running && _runtime.Address is { } address
            ? $"{address}:{_runtime.Port}"
            : "—";

        var sessions = _runtime.Server.ActiveSessions;
        SessionsText.Text = sessions == 0
            ? "нет подключений"
            : sessions == 1 ? "1 телефон в эфире" : $"{sessions} телефона в эфире";

        CollectorStateText.Text = !running
            ? "сервер остановлен"
            : !_runtime.Collector.Demand
                ? "сбор приостановлен: нет потребителей"
                : _runtime.Collector.Latest is { } frame
                    ? $"замеров: {frame.Snapshot.Seq}, обновление {_runtime.Collector.SamplePeriodMs} мс"
                    : "ждём первый замер";

        FirewallButton.Visibility = running ? Visibility.Visible : Visibility.Collapsed;
    }

    private void UpdateInvite()
    {
        if (!_runtime.Server.IsRunning)
        {
            if (InviteText.Text != "—")
            {
                QrImage.Source = null;
                InviteText.Text = "—";
                InviteTimerText.Text = string.Empty;
                _renderedInviteCode = null;
            }

            return;
        }

        var invite = _runtime.Pairing.CurrentInvite;
        if (invite is null || invite.IsExpired)
        {
            RenderInvite();
            return;
        }

        // Если QR ещё не нарисован для этого приглашения (окно открыли после старта сервера),
        // рисуем его сейчас. Раньше окно показывало таймер, но пустой белый квадрат.
        if (QrImage.Source is null || _renderedInviteCode != invite.Code)
        {
            RenderInvite();
            return;
        }

        InviteTimerText.Text = "приглашение действует " +
                               invite.Remaining.ToString(@"m\:ss", CultureInfo.InvariantCulture);
    }

    private void RenderInvite()
    {
        if (!_runtime.Server.IsRunning)
        {
            QrImage.Source = null;
            InviteText.Text = "—";
            InviteTimerText.Text = string.Empty;
            _renderedInviteCode = null;
            return;
        }

        var invite = _runtime.RefreshInvite();
        InviteText.Text = invite.Code;
        InviteTimerText.Text = "приглашение действует " +
                               invite.Remaining.ToString(@"m\:ss", CultureInfo.InvariantCulture);

        var payload = InvitePayload.Create(
            _runtime.Identity.HostIdText,
            _runtime.Address?.ToString() ?? string.Empty,
            _runtime.Port,
            _runtime.Identity.FingerprintSha256,
            invite.Code);

        try
        {
            QrImage.Source = RenderQr(payload.ToJson());
            _renderedInviteCode = invite.Code;
            DiagnosticText.Text = string.Empty;
        }
        catch (Exception ex)
        {
            _renderedInviteCode = null;
            QrImage.Source = null;
            DiagnosticText.Text = "Не удалось построить QR-код: " + ex.Message +
                                  " Введите данные вручную в приложении на телефоне.";
        }
    }

    private static BitmapImage? RenderQr(string text)
    {
        using var generator = new QRCodeGenerator();
        using var data = generator.CreateQrCode(text, QRCodeGenerator.ECCLevel.M, forceUtf8: true);
        var png = new PngByteQRCode(data).GetGraphic(8);

        var image = new BitmapImage();
        image.BeginInit();
        image.StreamSource = new MemoryStream(png);
        image.CacheOption = BitmapCacheOption.OnLoad;
        image.EndInit();
        image.Freeze();
        return image;
    }

    private void UpdateSensors()
    {
        var frame = _runtime.Collector.Latest;
        if (frame is not null && !ReferenceEquals(frame, _displayedFrame))
        {
            _displayedFrame = frame;
            if (!ReferenceEquals(frame.Catalog, _displayedCatalog))
            {
                _displayedCatalog = frame.Catalog;
                _byDeviceAndMetric = frame.Catalog.Sensors
                    .GroupBy(s => (s.DeviceId, s.MetricKey))
                    .ToDictionary(g => g.Key, g => g.First().SensorId);
                _deviceLabels = frame.Catalog.Devices.ToDictionary(d => d.DeviceId, d => d.Label, StringComparer.Ordinal);
            }

            var byId = frame.Snapshot.Samples.ToDictionary(s => s.SensorId, StringComparer.Ordinal);

            foreach (var descriptor in frame.Catalog.Sensors)
            {
                if (!_rowsBySensor.TryGetValue(descriptor.SensorId, out var row))
                {
                    row = new SensorRow(
                        descriptor.SensorId,
                        descriptor.Label,
                        _deviceLabels.GetValueOrDefault(descriptor.DeviceId, descriptor.DeviceId));
                    _rowsBySensor[descriptor.SensorId] = row;
                    _sensors.Add(row);
                    _sensorView.Refresh();
                }

                row.Group = _deviceLabels.GetValueOrDefault(descriptor.DeviceId, descriptor.DeviceId);
                var detail = row.Group;

                if (!byId.TryGetValue(descriptor.SensorId, out var reading))
                {
                    row.Display = "—";
                    row.Detail = detail + " · нет в свежем снимке";
                    row.ValueBrush = ValueOffline;
                    row.DetailBrush = DetailWarn;
                    continue;
                }

                if (reading.Status != SensorStatus.Ok || reading.Value is null)
                {
                    row.Display = "—";
                    row.Detail = $"{detail} · {StatusText(reading.Reason)}";
                    row.ValueBrush = ValueWaiting;
                    row.DetailBrush = DetailWarn;
                    continue;
                }

                row.Detail = detail;
                row.Display = FormatValue(descriptor, reading.Value.Value, _byDeviceAndMetric, byId);
                row.ValueBrush = ValueOk;
                row.DetailBrush = DetailOk;
            }
        }

        if (_sensors.Count == 0)
        {
            CollectorStateText.Text = _runtime.Server.IsRunning && !_runtime.Collector.Demand
                ? "сбор приостановлен: нет потребителей"
                : "датчики ещё не обнаружены";
        }
    }

    private void UpdateSelfStats()
    {
        var now = DateTime.UtcNow;
        var cpu = _self.TotalProcessorTime;
        var elapsed = (now - _lastStatsAt).TotalMilliseconds;

        if (elapsed > 0)
        {
            var percent = 100d * (cpu - _lastCpuTime).TotalMilliseconds / (elapsed * Environment.ProcessorCount);
            _self.Refresh();
            SelfStatsText.Text = string.Format(
                CultureInfo.CurrentCulture,
                "Потребление: {0:0.0} % CPU · {1:0} МБ",
                percent,
                _self.WorkingSet64 / 1024d / 1024d);
        }

        _lastCpuTime = cpu;
        _lastStatsAt = now;
    }

    private static string FormatValue(
        SensorDescriptor descriptor,
        double value,
        IReadOnlyDictionary<(string, string), string> byDeviceAndMetric,
        IReadOnlyDictionary<string, SensorReading> byId)
    {
        switch (descriptor.Unit)
        {
            case SensorUnit.Percent:
                return value.ToString("0.0", CultureInfo.CurrentCulture) + " %";

            case SensorUnit.Bytes:
                if (descriptor.MetricKey == "memory.used.bytes" &&
                    byDeviceAndMetric.TryGetValue((descriptor.DeviceId, "memory.total.bytes"), out var totalId) &&
                    byId.TryGetValue(totalId, out var total) &&
                    total.Value is { } totalValue)
                {
                    return $"{FormatGiB(value)} / {FormatGiB(totalValue)}";
                }

                return FormatBytes(value);

            case SensorUnit.BytesPerSecond:
                return FormatBytes(value) + "/с";

            case SensorUnit.Celsius:
                return value.ToString("0.0", CultureInfo.CurrentCulture) + " °C";

            case SensorUnit.Hertz:
                return (value / 1000.0).ToString("0", CultureInfo.CurrentCulture) + " МГц";

            case SensorUnit.Watt:
                return value.ToString("0", CultureInfo.CurrentCulture) + " Вт";

            case SensorUnit.Volt:
                return value.ToString("0.00", CultureInfo.CurrentCulture) + " В";

            case SensorUnit.Rpm:
                return value.ToString("0", CultureInfo.CurrentCulture) + " об/мин";

            default:
                return value.ToString("0.##", CultureInfo.CurrentCulture);
        }
    }

    private static string FormatGiB(double bytes) =>
        (bytes / 1024d / 1024d / 1024d).ToString("0.0", CultureInfo.CurrentCulture) + " ГиБ";

    private static string FormatBytes(double bytes) => bytes switch
    {
        >= 1024d * 1024d * 1024d => FormatGiB(bytes),
        >= 1024d * 1024d => (bytes / 1024d / 1024d).ToString("0", CultureInfo.CurrentCulture) + " МиБ",
        >= 1024d => (bytes / 1024d).ToString("0", CultureInfo.CurrentCulture) + " КиБ",
        _ => bytes.ToString("0", CultureInfo.CurrentCulture) + " Б",
    };

    private static string StatusText(string? reason) => reason switch
    {
        SensorReason.Warmup => "ждём первый замер",
        SensorReason.Unsupported => "датчик не поддерживается",
        SensorReason.NotApplicable => "неприменимо на этом ПК",
        SensorReason.PermissionDenied => "нужны дополнительные права",
        SensorReason.ProviderOffline => "источник недоступен",
        SensorReason.ReadFailed => "ошибка чтения",
        SensorReason.TimedOut => "источник не ответил",
        SensorReason.Expired => "значение устарело",
        null => "нет значения",
        _ => reason,
    };

    private void UpdateClients()
    {
        var clients = _runtime.Pairing.Clients;

        if (clients.Count == _clients.Count && clients.All(c => _clients.Any(row => row.ClientId == c.ClientId)))
        {
            return;
        }

        _clients.Clear();
        foreach (var client in clients)
        {
            _clients.Add(new ClientRow(
                client.ClientId,
                client.Name,
                "сопряжён " + client.PairedAtUtc.ToLocalTime().ToString("dd.MM.yyyy HH:mm", CultureInfo.CurrentCulture)));
        }

        EmptyClientsText.Visibility = _clients.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
    }

    private async void OnToggleServer(object sender, RoutedEventArgs e)
    {
        await ToggleServerAsync().ConfigureAwait(true);
    }

    public async Task ToggleServerAsync()
    {
        if (_runtime.Server.IsRunning)
        {
            await _runtime.StopAsync().ConfigureAwait(true);
            DiagnosticText.Text = "Сервер остановлен. Телефоны не получают данные.";
        }
        else
        {
            await StartServerAsync().ConfigureAwait(true);
        }

        UpdateServerState();
        UpdateInvite();
    }

    private void OnRefreshInvite(object sender, RoutedEventArgs e)
    {
        if (!_runtime.Server.IsRunning)
        {
            DiagnosticText.Text = "Сначала запустите сервер.";
            return;
        }

        RenderInvite();
    }

    private void OnCopyInvite(object sender, RoutedEventArgs e)
    {
        var payload = _runtime.BuildInvitePayload();
        if (payload is null)
        {
            DiagnosticText.Text = "Данные подключения доступны только при работающем сервере.";
            return;
        }

        try
        {
            Clipboard.SetText(payload);
            DiagnosticText.Text = "Данные подключения скопированы. Вставьте их в приложении на телефоне.";
        }
        catch (Exception)
        {
            DiagnosticText.Text = "Буфер обмена занят другим приложением.";
        }
    }

    private void OnHideClick(object sender, RoutedEventArgs e) => Close();

    private void OnFirewallClick(object sender, RoutedEventArgs e)
    {
        if (FirewallRule.IsPresent())
        {
            DiagnosticText.Text = "Правило брандмауэра уже добавлено.";
            return;
        }

        DiagnosticText.Text = FirewallRule.TryAdd()
            ? "Windows запросил подтверждение правила. Разрешите доступ для частной сети."
            : "Не удалось добавить правило: запрос на повышение прав отклонён.";
    }

    private void OnRevokeClient(object sender, RoutedEventArgs e)
    {
        if ((sender as FrameworkElement)?.Tag is not string clientId)
        {
            return;
        }

        _runtime.Pairing.Revoke(clientId);
        DiagnosticText.Text = "Доступ телефона отозван, его поток закрыт.";
        UpdateClients();
        UpdateServerState();
    }

    private static Brush Frozen(string color)
    {
        var brush = new SolidColorBrush((Color)ColorConverter.ConvertFromString(color));
        brush.Freeze();
        return brush;
    }
}

public sealed class SensorRow(string sensorId, string label, string group) : INotifyPropertyChanged
{
    private string _display = "—";
    private string _detail = string.Empty;
    private string _group = group;
    private Brush _valueBrush = Brushes.Gray;
    private Brush _detailBrush = Brushes.Gray;

    public event PropertyChangedEventHandler? PropertyChanged;

    public string SensorId { get; } = sensorId;

    public string Label { get; } = label;

    public string Group
    {
        get => _group;
        set => Set(ref _group, value);
    }

    public string Display
    {
        get => _display;
        set => Set(ref _display, value);
    }

    public string Detail
    {
        get => _detail;
        set => Set(ref _detail, value);
    }

    public Brush ValueBrush
    {
        get => _valueBrush;
        set => Set(ref _valueBrush, value);
    }

    public Brush DetailBrush
    {
        get => _detailBrush;
        set => Set(ref _detailBrush, value);
    }

    private void Set<T>(ref T field, T value, [CallerMemberName] string? name = null)
    {
        if (EqualityComparer<T>.Default.Equals(field, value))
        {
            return;
        }

        field = value;
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(name));
    }
}

public sealed class ClientRow(string clientId, string name, string detail)
{
    public string ClientId { get; } = clientId;

    public string Name { get; } = name;

    public string Detail { get; } = detail;
}
