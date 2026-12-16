using Avalonia;
using Avalonia.Controls;
using Avalonia.Controls.ApplicationLifetimes;
using Avalonia.Layout;
using Avalonia.Media;
using Avalonia.Threading;
using Nook.Core;

namespace Nook.Desktop;

internal sealed class AgentMenu(Agent agent, TrayIcon tray, IClassicDesktopStyleApplicationLifetime desktop)
{
    private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromSeconds(1) };
    // Avalonia.Native keeps a reference to the original tray menu on macOS.
    private readonly NativeMenu _menu = tray.Menu ?? throw new InvalidOperationException("未创建托盘菜单");
    private readonly NativeMenuItem _service = Info();
    private readonly NativeMenuItem _discovery = Info();
    private readonly NativeMenuItem _usb = Info();
    private readonly NativeMenuItem _metrics = Info();
    private readonly NativeMenuItem _codex = Info();
    private readonly NativeMenuItem _error = Info();
    private readonly TextBlock _summary = new() { LineHeight = 24, TextWrapping = TextWrapping.Wrap };
    private readonly StackPanel _buttons = new() { Spacing = 8 };
    private Window? _window;
    private Window? _confirmation;
    private AgentStatus? _previous;
    private string? _lastError;
    private bool _busy;

    public void Start(bool hasTray)
    {
        _menu.Items.Clear();
        _menu.Add(Info($"Nook  ·  {agent.Status.Name}"));
        _menu.Add(_service);
        _menu.Add(_discovery);
        _menu.Add(_usb);
        _menu.Add(_metrics);
        _menu.Add(_codex);
        _menu.Add(_error);
        if (hasTray)
        {
            tray.Clicked += (_, _) => ShowWindow();
        }
        else
        {
            tray.IsVisible = false;
            ShowWindow();
        }
        Refresh();
        _timer.Tick += (_, _) => Refresh();
        _timer.Start();
        desktop.Exit += (_, _) => _timer.Stop();
    }

    private void Refresh()
    {
        var status = agent.Status;
        if (_previous == null || status.UsbEnabled != _previous.UsbEnabled ||
            status.Paired != _previous.Paired || !status.PendingCodes.SequenceEqual(_previous.PendingCodes))
        {
            RebuildActions(status);
        }
        _previous = status;
        _service.Header = status.Service;
        _discovery.Header = status.Discovery;
        _usb.Header = status.Usb;
        _metrics.Header = status.Metrics;
        _codex.Header = status.Codex;
        _codex.IsVisible = status.Codex != null;
        _error.Header = _lastError ?? status.Error;
        _error.IsVisible = _error.Header != null;
        if (_window?.IsVisible == true)
        {
            var lines = new[] { status.Service, status.Discovery, status.Usb, status.Metrics, status.Codex, _error.Header };
            _summary.Text = string.Join(Environment.NewLine, lines.Where(text => text != null));
        }
    }

    private static NativeMenuItem Info(string label = "") => new(label) { IsEnabled = false };

    private void RebuildActions(AgentStatus status)
    {
        tray.ToolTipText = status.PendingCodes.Count == 0 ? "Nook" : "Nook · 请核对平板比对码";
        while (_menu.Items[^1] != _error) _menu.Items.RemoveAt(_menu.Items.Count - 1);
        _buttons.Children.Clear();

        void AddAction(string label, Action run)
        {
            var item = new NativeMenuItem(label);
            item.Click += (_, _) => run();
            _menu.Add(item);
            var button = new Button { Content = label, HorizontalAlignment = HorizontalAlignment.Stretch };
            button.Click += (_, _) => run();
            _buttons.Children.Add(button);
        }

        if (status.PendingCodes.Count > 0)
        {
            var note = status.Paired ? "请核对比对码，新配对将替换原平板" : "请核对平板显示的比对码";
            _menu.Add(new NativeMenuItemSeparator());
            _menu.Add(Info(note));
            _buttons.Children.Add(new TextBlock { Text = note });
            foreach (var code in status.PendingCodes)
            {
                AddAction($"确认配对  {code}", () => Run(() => agent.ApproveAsync(code)));
                AddAction($"拒绝  {code}", () => Run(() => agent.RejectAsync(code)));
            }
        }
        _menu.Add(new NativeMenuItemSeparator());
        AddAction(status.UsbEnabled ? "暂停 USB 转发" : "恢复 USB 转发",
            () => Run(() => agent.SetUsbEnabledAsync(!status.UsbEnabled)));
        if (status.Paired) AddAction("取消配对…", ConfirmUnpair);
        _menu.Add(new NativeMenuItemSeparator());
        AddAction("退出 Nook", () => desktop.Shutdown());
    }

    private async void Run(Func<Task> command)
    {
        if (_busy) return;
        _busy = true;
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
        if (_window != null)
        {
            _window.Show();
            _window.WindowState = WindowState.Normal;
            _window.Activate();
            Refresh();
            return;
        }
        _window = new Window
        {
            Title = "Nook",
            Icon = App.LoadIcon("Nook.png"),
            Width = 380,
            MaxHeight = 650,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterScreen,
            Content = new ScrollViewer
            {
                Content = new StackPanel
                {
                    Margin = new Thickness(24), Spacing = 16,
                    Children =
                    {
                        new TextBlock { Text = agent.Status.Name, FontWeight = FontWeight.SemiBold, FontSize = 22 },
                        _summary, _buttons
                    }
                }
            }
        };
        _window.Closing += (_, e) =>
        {
            if (e.CloseReason != WindowCloseReason.WindowClosing || !tray.IsVisible) return;
            e.Cancel = true;
            _window.Hide();
        };
        if (!tray.IsVisible)
        {
            desktop.MainWindow = _window;
            desktop.ShutdownMode = ShutdownMode.OnMainWindowClose;
        }
        _window.Show();
        Refresh();
    }

    private void ConfirmUnpair()
    {
        if (_confirmation != null)
        {
            _confirmation.Activate();
            return;
        }
        var keep = new Button { Content = "保留", IsCancel = true };
        var unpair = new Button { Content = "取消配对" };
        var dialog = new Window
        {
            Title = "取消与平板的配对？",
            Width = 380,
            CanResize = false,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterScreen,
            Content = new StackPanel
            {
                Margin = new Thickness(24), Spacing = 20,
                Children =
                {
                    new TextBlock
                    {
                        Text = "这台电脑将立即停止向平板发送数据。再次连接时需要重新配对。",
                        TextWrapping = TextWrapping.Wrap
                    },
                    new StackPanel
                    {
                        Orientation = Orientation.Horizontal, Spacing = 10,
                        HorizontalAlignment = HorizontalAlignment.Right, Children = { keep, unpair }
                    }
                }
            }
        };
        _confirmation = dialog;
        dialog.Closed += (_, _) => _confirmation = null;
        keep.Click += (_, _) => dialog.Close();
        unpair.Click += (_, _) =>
        {
            dialog.Close();
            Run(agent.UnpairAsync);
        };
        dialog.Show();
        dialog.Activate();
    }
}
