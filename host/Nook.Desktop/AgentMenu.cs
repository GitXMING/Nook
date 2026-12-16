using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Threading;
using Nook.Core;

namespace Nook.Desktop;

internal sealed class AgentMenu(Agent agent, TrayIcon tray, IClassicDesktopStyleApplicationLifetime desktop,
    DesktopSettings settings)
{
    private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromSeconds(1) };
    // Avalonia.Native keeps a reference to the original tray menu on macOS.
    private readonly NativeMenu _menu = tray.Menu ?? throw new InvalidOperationException("未创建托盘菜单");
    private readonly NativeMenuItem _service = new("") { IsEnabled = false };
    private readonly NativeMenuItem _error = new("") { IsEnabled = false };
    private readonly NativeMenuItem _usb = new("");
    private ManagementWindow? _window;
    private AgentStatus? _previous;
    private string? _lastError;
    private bool _busy;

    public void Start(bool hasTray)
    {
        if (hasTray)
        {
            _menu.Items.Clear();
            _menu.Add(_service);
            _menu.Add(_error);
            _menu.Add(new NativeMenuItemSeparator());
            _menu.Add(Item("打开管理窗口", ShowWindow));
            _menu.Add(_usb);
            _usb.Click += (_, _) =>
            {
                if (_previous is { } status) Run(() => agent.SetUsbEnabledAsync(!status.UsbEnabled));
            };
            tray.Clicked += (_, _) => ShowWindow();
        }
        else
        {
            tray.IsVisible = false;
        }

        if (!hasTray || settings.ShowOnStart) ShowWindow();
        else Refresh();
        _timer.Tick += (_, _) => Refresh();
        _timer.Start();
        desktop.Exit += (_, _) => _timer.Stop();
    }

    private void Refresh()
    {
        var status = agent.Status;
        if (tray.IsVisible)
        {
            if (status.Service != _previous?.Service) _service.Header = status.Service;
            if (status.UsbEnabled != _previous?.UsbEnabled)
                _usb.Header = status.UsbEnabled ? "暂停 USB 转发" : "恢复 USB 转发";
            _usb.IsEnabled = !_busy;
            _error.Header = _lastError;
            _error.IsVisible = _lastError != null;
            if (_previous == null || !status.Pending.SequenceEqual(_previous.Pending))
                RebuildRequests(status.Pending);
            if (status.Pending.Count > 0)
            {
                foreach (var item in _menu.Items)
                    if (item is NativeMenuItem { Menu: not null } request) request.IsEnabled = !_busy;
            }
        }
        _previous = status;
        if (_window?.IsVisible == true) _window.Refresh(status, _lastError, _busy);
    }

    private static NativeMenuItem Item(string label, Action run)
    {
        var item = new NativeMenuItem(label);
        item.Click += (_, _) => run();
        return item;
    }

    private void RebuildRequests(IReadOnlyList<PairingRequest> requests)
    {
        tray.ToolTipText = requests.Count == 0 ? "Nook" : "Nook · 请核对配对码";
        while (_menu.Items[^1] != _usb) _menu.Items.RemoveAt(_menu.Items.Count - 1);
        if (requests.Count > 0) _menu.Add(new NativeMenuItemSeparator());
        foreach (var request in requests)
        {
            _menu.Add(new NativeMenuItem($"核对 {request.Code} · {request.Model}")
            {
                Menu = new NativeMenu
                {
                    Item("确认配对", () => Run(() => agent.ApproveAsync(request.Code))),
                    Item("拒绝", () => Run(() => agent.RejectAsync(request.Code)))
                }
            });
        }
        _menu.Add(new NativeMenuItemSeparator());
        _menu.Add(Item("退出 Nook", () => desktop.Shutdown()));
    }

    private async void Run(Func<Task> command)
    {
        if (_busy) return;
        _busy = true;
        Refresh();
        try
        {
            await Task.Run(command);
            _lastError = null;
        }
        catch (Exception error)
        {
            _lastError = error.Message;
        }
        finally
        {
            _busy = false;
            Refresh();
        }
    }

    private void ShowWindow()
    {
        if (_window == null)
        {
            _window = new ManagementWindow(agent, settings, tray.IsVisible, Run, () => desktop.Shutdown());
            if (tray.IsVisible)
            {
                _window.Closing += (_, e) =>
                {
                    if (e.CloseReason != WindowCloseReason.WindowClosing) return;
                    e.Cancel = true;
                    _window.Hide();
                };
            }
            else
            {
                desktop.MainWindow = _window;
                desktop.ShutdownMode = ShutdownMode.OnMainWindowClose;
            }
        }

        if (!_window.IsVisible) _window.Show();
        if (_window.WindowState == WindowState.Minimized) _window.WindowState = WindowState.Normal;
        _window.Activate();
        Refresh();
    }
}
