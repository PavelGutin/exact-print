# Exact Print

An Android print service for printing photos at an exact physical size from any app's **Print** command.

**Status: feasibility testing.** The current release is a diagnostic. It appears as a printer and
reports what an app such as Google Photos sends to it. It does not print anything on paper.

The diagnostic has no internet permission. It asks for photo access to check whether the original of a
printed photo can be found on the phone. Received PDFs are analyzed and then deleted;
only a text report, which includes the photo's file name, is kept on the phone.

## Use the diagnostic

1. Install the APK from [Releases](../../releases).
2. Open Exact Print Diagnostic, tap **Print settings**, and turn on the service.
3. In Google Photos, choose Print and select **Exact Print Diagnostic** as the printer.
4. Print the same photo with paper size Letter, Test: Letter x4, and Test: Square.
5. Return to the app and tap **Copy report**.

Licensed under Apache 2.0.
