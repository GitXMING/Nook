using Avalonia;
using Avalonia.Controls;
using Avalonia.Interactivity;
using Avalonia.Layout;
using Avalonia.Media;
using Nook.Core;

namespace Nook.Desktop;

internal sealed class ManagementWindow : Window
{
    private readonly Agent _agent;
    private readonly DesktopSettings _settings;
    private readonly Action<Func<Task>> _run;
    private readonly TextBlock _name = Heading("");
    private readonly TextBlock _summary = Text();
    private readonly TextBlock _error = Text();
    private readonly StackPanel _devices = new() { Spacing = 16 };
    private readonly TextBlock _usage = Text();
    private readonly TextBlock _usageError = Text();
    private readonly TextBlock _scope = Text();
    private readonly TextBlock _discovery = Text();
    private readonly TextBlock _usbStatus = Text();
    private readonly ToggleSwitch _usb = Switch("USB 转发");
    private readonly ToggleSwitch _showOnStart = Switch("Nook 启动时打开管理窗口");
    private AgentStatus? _previous;

    public ManagementWindow(Agent agent, DesktopSettings settings, bool hasTray, Action<Func<Task>> run, Action exit)
    {
        _agent = agent;
        _settings = settings;
        _run = run;
        Title = "Nook · 管理窗口";
        Icon = App.LoadIcon("Nook.png");
        Width = 620;
        Height = 500;
        MinWidth = 460;
        MinHeight = 360;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;

        var configure = ActionButton("配置共享…", async (_, _) => await new SharingWindow(agent).ShowDialog(this));
        _usb.IsCheckedChanged += (_, _) =>
        {
            bool enabled = _usb.IsChecked == true;
            if (_previous?.UsbEnabled != enabled) run(() => agent.SetUsbEnabledAsync(enabled));
        };
        _showOnStart.IsVisible = hasTray;
        _showOnStart.IsCheckedChanged += (_, _) =>
        {
            bool enabled = _showOnStart.IsChecked == true;
            if (enabled == settings.ShowOnStart) return;
            run(() =>
            {
                settings.SetShowOnStart(enabled);
                return Task.CompletedTask;
            });
        };

        _name.FontSize = 22;
        _name.MaxLines = 1;
        _name.TextTrimming = TextTrimming.CharacterEllipsis;
        var overview = new StackPanel
        {
            Spacing = 8, Margin = new Thickness(0, 0, 0, 16),
            Children = { _name, _summary, _error }
        };
        DockPanel.SetDock(overview, Dock.Top);
        var pages = new TabControl
        {
            HorizontalContentAlignment = HorizontalAlignment.Stretch,
            VerticalContentAlignment = VerticalAlignment.Stretch,
            Items =
            {
                Page("设备", _devices),
                Page("数据源", new StackPanel
                {
                    Spacing = 12,
                    Children = { Row(Heading("共享范围"), configure), _scope, _usage, _usageError }
                }),
                Page("设置", new StackPanel
                {
                    Spacing = 16,
                    Children =
                    {
                        _discovery,
                        new StackPanel { Spacing = 4, Children = { _usb, _usbStatus } },
                        _showOnStart,
                        ActionButton("退出 Nook", (_, _) => exit())
                    }
                })
            }
        };
        Content = new DockPanel { Margin = new Thickness(24), Children = { overview, pages } };
    }

    public void Refresh(AgentStatus status, string? commandError, bool busy)
    {
        _name.Text = status.Name;
        _summary.Text = $"{status.Service}\n{status.Metrics}";
        _error.Text = commandError ?? status.Error;
        _error.IsVisible = _error.Text != null;
        if (_previous == null || !status.Displays.SequenceEqual(_previous.Displays) ||
            !status.Pending.SequenceEqual(_previous.Pending))
            RebuildDevices(status);
        if (status.Sharing != _previous?.Sharing)
        {
            var scope = status.Sharing;
            var parts = new List<string>();
            if (scope.Total) parts.Add("今日总用量");
            if (scope.Providers) parts.Add("服务商分项");
            if (scope.Accounts.Length > 0) parts.Add($"{scope.Accounts.Length} 个订阅的额度");
            _scope.Text = string.Join(" · ", parts);
            _scope.IsVisible = scope.Enabled;
        }
        _usage.Text = status.UsageStatus;
        _usageError.Text = status.UsageError;
        _usageError.IsVisible = status.UsageError != null;
        _discovery.Text = status.Discovery;
        _usbStatus.Text = status.Usb;
        _devices.IsEnabled = _usb.IsEnabled = _showOnStart.IsEnabled = !busy;
        _previous = status;
        // Reflect the committed values, including failed saves and changes made through the CLI.
        if (!busy)
        {
            _usb.IsChecked = status.UsbEnabled;
            _showOnStart.IsChecked = _settings.ShowOnStart;
        }
    }

    private void RebuildDevices(AgentStatus status)
    {
        var rows = _devices.Children;
        rows.Clear();
        if (status.Pending.Count > 0)
        {
            rows.Add(Heading("待确认"));
            foreach (var request in status.Pending)
            {
                rows.Add(DeviceRow($"比对码 {request.Code}", request.Model,
                    ActionButton("确认配对", (_, _) => _run(() => _agent.ApproveAsync(request.Code))),
                    ActionButton("拒绝", (_, _) => _run(() => _agent.RejectAsync(request.Code)))));
            }
        }
        if (status.Displays.Count == 0)
        {
            if (status.Pending.Count == 0) rows.Add(Text("尚未配对屏幕"));
            return;
        }
        rows.Add(Heading("已配对"));
        foreach (var display in status.Displays)
        {
            rows.Add(DeviceRow(display.Name, $"{display.Id} · {display.Transport}",
                ActionButton("重命名…", async (_, _) => await RenameAsync(display)),
                ActionButton("取消配对…", async (_, _) => await ConfirmUnpairAsync(display))));
        }
    }

    private static TabItem Page(string title, Control content) => new()
    {
        Header = title,
        Content = new ScrollViewer { Margin = new Thickness(0, 16, 0, 0), Content = content }
    };

    private static TextBlock Text(string? text = null) => new()
    {
        Text = text, TextWrapping = TextWrapping.Wrap, LineHeight = 22
    };

    private static TextBlock Heading(string text) => new()
    {
        Text = text, FontSize = 16, FontWeight = FontWeight.SemiBold, TextWrapping = TextWrapping.Wrap
    };

    private static ToggleSwitch Switch(string label) => new() { OnContent = label, OffContent = label };

    private static Button ActionButton(string label, EventHandler<RoutedEventArgs> onClick)
    {
        var button = new Button { Content = label };
        button.Click += onClick;
        return button;
    }

    private static DockPanel Row(Control label, Control actions)
    {
        actions.Margin = new Thickness(16, 0, 0, 0);
        actions.VerticalAlignment = label.VerticalAlignment = VerticalAlignment.Center;
        DockPanel.SetDock(actions, Dock.Right);
        return new DockPanel { Children = { actions, label } };
    }

    private static DockPanel DeviceRow(string title, string detail, Button primary, Button secondary) =>
        Row(new StackPanel
        {
            Spacing = 4,
            Children =
            {
                new TextBlock { Text = title, TextWrapping = TextWrapping.Wrap, FontWeight = FontWeight.SemiBold },
                Text(detail)
            }
        }, new StackPanel { Orientation = Orientation.Horizontal, Spacing = 8, Children = { primary, secondary } });

    private async Task RenameAsync(DisplayStatus display)
    {
        var name = new TextBox
        {
            Text = display.Alias, PlaceholderText = "使用设备型号", MaxLength = DisplayStatus.MaxNameLength
        };
        if (!await ShowDeviceDialogAsync(display, "重命名屏幕", name, "保存")) return;
        var value = name.Text ?? string.Empty;
        _run(() => _agent.RenameAsync(display.Id, value));
    }

    private async Task ConfirmUnpairAsync(DisplayStatus display)
    {
        var notice = Text("这台屏幕的所有通道将立即断开。再次连接时需要重新配对。");
        if (await ShowDeviceDialogAsync(display, "取消配对？", notice, "取消配对"))
            _run(() => _agent.UnpairAsync(display.Id));
    }

    private Task<bool> ShowDeviceDialogAsync(DisplayStatus display, string title, Control content, string confirmText)
    {
        var cancel = new Button { Content = "返回", IsCancel = true };
        var confirm = new Button { Content = confirmText, IsDefault = content is TextBox };
        var dialog = new Window
        {
            Title = title,
            Width = 380,
            CanResize = false,
            SizeToContent = SizeToContent.Height,
            WindowStartupLocation = WindowStartupLocation.CenterOwner,
            Content = new StackPanel
            {
                Margin = new Thickness(24), Spacing = 20,
                Children =
                {
                    Heading($"{display.Name} · {display.Id}"),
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
            // A tray command can start while the confirmation is open.
            if (_devices.IsEnabled) dialog.Close(true);
        };
        if (content is TextBox name) dialog.Opened += (_, _) =>
        {
            name.Focus();
            name.SelectAll();
        };
        return dialog.ShowDialog<bool>(this);
    }
}
