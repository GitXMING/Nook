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
    private readonly NativeMenuItem _usage = Info();
    private readonly NativeMenuItem _error = Info();
    private readonly TextBlock _summary = new() { LineHeight = 24, TextWrapping = TextWrapping.Wrap };
    private readonly StackPanel _buttons = new() { Spacing = 8 };
    private Window? _window;
    private Window? _dialog;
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
        _menu.Add(_usage);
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
            !status.Displays.SequenceEqual(_previous.Displays) || !status.Pending.SequenceEqual(_previous.Pending))
        {
            RebuildActions(status);
        }
        _previous = status;
        _service.Header = status.Service;
        _discovery.Header = status.Discovery;
        _usb.Header = status.Usb;
        _metrics.Header = status.Metrics;
        _usage.Header = status.UsageStatus;
        _error.Header = _lastError ?? status.Error;
        _error.IsVisible = _error.Header != null;
        if (_window?.IsVisible == true)
        {
            var lines = new[] { status.Service, status.Discovery, status.Usb, status.Metrics, status.UsageStatus, _error.Header };
            _summary.Text = string.Join(Environment.NewLine, lines.Where(text => text != null));
        }
    }

    private static NativeMenuItem Info(string label = "") => new(label) { IsEnabled = false };

    private static void AddAction(NativeMenu menu, StackPanel buttons, string label, Action run)
    {
        var item = new NativeMenuItem(label);
        item.Click += (_, _) => run();
        menu.Add(item);
        var button = new Button { Content = label, HorizontalAlignment = HorizontalAlignment.Stretch };
        button.Click += (_, _) => run();
        buttons.Children.Add(button);
    }

    private void AddDevice(string label, string primary, Action onPrimary, string secondary, Action onSecondary)
    {
        var menu = new NativeMenu();
        var actions = new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8 };
        AddAction(menu, actions, primary, onPrimary);
        AddAction(menu, actions, secondary, onSecondary);
        _menu.Add(new NativeMenuItem(label) { Menu = menu });
        _buttons.Children.Add(new TextBlock
        {
            Text = label, TextWrapping = TextWrapping.Wrap, Margin = new Thickness(0, 8, 0, 0)
        });
        _buttons.Children.Add(actions);
    }

    private void RebuildActions(AgentStatus status)
    {
        tray.ToolTipText = status.Pending.Count == 0 ? "Nook" : "Nook · 请核对配对码";
        while (_menu.Items[^1] != _error) _menu.Items.RemoveAt(_menu.Items.Count - 1);
        _buttons.Children.Clear();

        if (status.Pending.Count > 0)
        {
            _menu.Add(new NativeMenuItemSeparator());
            foreach (var request in status.Pending)
            {
                AddDevice($"核对 {request.Code} · {request.Model}",
                    "确认配对", () => Run(() => agent.ApproveAsync(request.Code)),
                    "拒绝", () => Run(() => agent.RejectAsync(request.Code)));
            }
        }

        if (status.Displays.Count > 0)
        {
            _menu.Add(new NativeMenuItemSeparator());
            foreach (var display in status.Displays)
            {
                AddDevice(display.Summary, "重命名…", () => Rename(display), "取消配对…", () => ConfirmUnpair(display));
            }
        }
        _menu.Add(new NativeMenuItemSeparator());
        AddAction(_menu, _buttons, "Magpie 共享…", ShowSharing);
        AddAction(_menu, _buttons, status.UsbEnabled ? "暂停 USB 转发" : "恢复 USB 转发",
            () => Run(() => agent.SetUsbEnabledAsync(!status.UsbEnabled)));
        _menu.Add(new NativeMenuItemSeparator());
        AddAction(_menu, _buttons, "退出 Nook", () => desktop.Shutdown());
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

    private void ShowSharing()
    {
        if (_dialog is SharingWindow sharing)
        {
            sharing.Activate();
            return;
        }
        OpenDialog(new SharingWindow(agent));
    }

    private void OpenDialog(Window dialog)
    {
        // The tray remains accessible while a dialog is open. Never reuse another screen's confirmation.
        _dialog?.Close();
        _dialog = dialog;
        dialog.Closed += (_, _) => _dialog = null;
        dialog.Show();
        dialog.Activate();
    }

    private void Rename(DisplayStatus display)
    {
        var name = new TextBox
        {
            Text = display.Alias, PlaceholderText = "使用设备型号", MaxLength = DisplayStatus.MaxNameLength
        };
        ShowDeviceDialog(display, "重命名屏幕", name, "保存", () =>
        {
            var value = name.Text ?? string.Empty;
            Run(() => agent.RenameAsync(display.Id, value));
        });
    }

    private void ConfirmUnpair(DisplayStatus display)
    {
        var notice = new TextBlock
        {
            Text = "这台屏幕的所有通道将立即断开。再次连接时需要重新配对。",
            TextWrapping = TextWrapping.Wrap
        };
        ShowDeviceDialog(display, "取消配对？", notice, "取消配对", () => Run(() => agent.UnpairAsync(display.Id)));
    }

    private void ShowDeviceDialog(DisplayStatus display, string title, Control content, string confirmText, Action submit)
    {
        var cancel = new Button { Content = "返回", IsCancel = true };
        var confirm = new Button { Content = confirmText, IsDefault = content is TextBox };
        var dialog = new Window
        {
            Title = title,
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
                        Text = $"{display.Name} · {display.Id}",
                        FontWeight = FontWeight.SemiBold, TextWrapping = TextWrapping.Wrap
                    },
                    content,
                    new StackPanel
                    {
                        Orientation = Orientation.Horizontal, Spacing = 10,
                        HorizontalAlignment = HorizontalAlignment.Right, Children = { cancel, confirm }
                    }
                }
            }
        };
        cancel.Click += (_, _) => dialog.Close();
        confirm.Click += (_, _) =>
        {
            if (_busy) return;
            dialog.Close();
            submit();
        };
        OpenDialog(dialog);
        if (content is TextBox name)
        {
            name.Focus();
            name.SelectAll();
        }
    }
}
