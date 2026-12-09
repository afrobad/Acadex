
import { Outlet, useLocation } from 'react-router-dom';
import Sidebar from './Sidebar';
import Topbar from './Topbar';

const pages = {
    '/dashboard': [
        'Dashboard',
        'Your academic workspace at a glance'
    ],
    '/registration': [
        'Course Registration',
        'Review academic history, offered courses and enroll students'
    ],
    '/performance': [
        'Performance Analysis',
        'Understand student academic performance'
    ],
    '/early-warnings': [
        'Early Warnings',
        'Identify students who may need support'
    ],
    '/early-warnings/auto-upload-marks': [
        'Auto Upload Marks',
        'Upload and validate assessment marks'
    ],
    '/early-warnings/assessment-template-generator': [
        'Assessment Marking Template Generator',
        'Create a consistent assessment rubric'
    ],
    '/early-warnings/makeup-request': [
        'Makeup Request',
        'Manage assessment makeup requests'
    ],
    '/ai-advisor': [
        'AI Academic Advisor',
        'Academic information assistance'
    ]
};

export default function DashboardLayout() {
    const [t, s] = pages[useLocation().pathname] || pages['/dashboard'];

    return (
        <div className='shell'>
            <Sidebar />

            <div className='main'>
                <Topbar
                    title={t}
                    subtitle={s}
                />

                <main className='content'>
                    <Outlet />
                </main>
            </div>
        </div>
    );
}
