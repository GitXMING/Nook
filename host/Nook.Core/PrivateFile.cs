namespace Nook.Core;

internal static class PrivateFile
{
    public static void Write(string file, byte[] contents, bool overwrite)
    {
        var options = new FileStreamOptions { Mode = FileMode.CreateNew, Access = FileAccess.Write };
        if (!OperatingSystem.IsWindows())
            options.UnixCreateMode = UnixFileMode.UserRead | UnixFileMode.UserWrite;

        string temporary = file + "." + Path.GetRandomFileName();
        try
        {
            using (var stream = new FileStream(temporary, options))
                stream.Write(contents);
            File.Move(temporary, file, overwrite);
        }
        finally
        {
            File.Delete(temporary);
        }
    }
}
